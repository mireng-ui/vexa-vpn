package com.vexa.vpn

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

object KeyParser {

    fun parseMany(text: String): List<Server> =
        text.lines().mapNotNull { parse(it) }

    fun parse(line: String): Server? {
        val s = line.trim()
        return try {
            when {
                s.startsWith("vless://") -> uri(s, Proto.VLESS)
                s.startsWith("hy2://") || s.startsWith("hysteria2://") -> uri(s, Proto.HYSTERIA2)
                s.startsWith("trojan://") -> uri(s, Proto.TROJAN)
                s.startsWith("vmess://") -> vmess(s)
                s.startsWith("ss://") -> ss(s)
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun uri(s: String, p: Proto): Server {
        val u = URI(s)
        val name = u.rawFragment?.let { URLDecoder.decode(it, "UTF-8") } ?: u.host
        return Server(name = name, proto = p, host = u.host, port = u.port, raw = s)
    }

    private fun vmess(s: String): Server {
        val j = JSONObject(b64(s.removePrefix("vmess://")))
        val host = j.getString("add")
        return Server(
            name = j.optString("ps", host),
            proto = Proto.VMESS,
            host = host,
            port = j.get("port").toString().toInt(),
            raw = s,
        )
    }

    private fun ss(s: String): Server {
        val body = s.removePrefix("ss://")
        val name = body.substringAfter('#', "").let { if (it.isEmpty()) null else URLDecoder.decode(it, "UTF-8") }
        val main = body.substringBefore('#').substringBefore('?')
        val hostPort = if ('@' in main) main.substringAfterLast('@') else b64(main).substringAfterLast('@')
        val host = hostPort.substringBeforeLast(':')
        val port = hostPort.substringAfterLast(':').toInt()
        return Server(name = name ?: host, proto = Proto.SHADOWSOCKS, host = host, port = port, raw = s)
    }

    private fun b64(s: String): String {
        val t = s.trim().replace('-', '+').replace('_', '/')
        val padded = t + "=".repeat((4 - t.length % 4) % 4)
        return String(Base64.getMimeDecoder().decode(padded))
    }

    /** Собирает полный JSON-конфиг sing-box для выбранного сервера. */
    fun buildConfig(server: Server): String {
        val outbound = when (server.proto) {
            Proto.VLESS -> buildVlessOutbound(server)
            Proto.HYSTERIA2 -> buildHysteria2Outbound(server)
            Proto.TROJAN -> buildTrojanOutbound(server)
            Proto.VMESS -> buildVmessOutbound(server)
            Proto.SHADOWSOCKS -> buildShadowsocksOutbound(server)
        }

        val dns = JSONObject().apply {
            put("servers", JSONArray().apply {
                put(JSONObject().apply {
                    put("tag", "remote")
                    put("address", "https://1.1.1.1/dns-query")
                    put("detour", "proxy")
                })
                put(JSONObject().apply {
                    put("tag", "local")
                    put("address", "local")
                    put("detour", "direct")
                })
            })
        }

        val inbounds = JSONArray().put(
            JSONObject().apply {
                put("type", "tun")
                put("tag", "tun-in")
                put("address", JSONArray().put("172.19.0.1/30"))
                put("auto_route", true)
                put("strict_route", true)
                put("stack", "mixed")
            }
        )

        val outbounds = JSONArray().apply {
            put(outbound)
            put(JSONObject().apply {
                put("type", "direct")
                put("tag", "direct")
            })
        }

        val route = JSONObject().apply {
            put("auto_detect_interface", true)
            put("final", "proxy")
        }

        return JSONObject().apply {
            put("log", JSONObject().put("level", "info"))
            put("dns", dns)
            put("inbounds", inbounds)
            put("outbounds", outbounds)
            put("route", route)
        }.toString(2)
    }

    private fun parseQueryParams(raw: String): Pair<Uri, Map<String, String>> {
        val uri = Uri.parse(raw)
        val params = mutableMapOf<String, String>()
        for (key in uri.queryParameterNames) {
            uri.getQueryParameter(key)?.let { params[key] = it }
        }
        return uri to params
    }

    private fun buildVlessOutbound(server: Server): JSONObject {
        val (uri, params) = parseQueryParams(server.raw)
        return JSONObject().apply {
            put("type", "vless")
            put("tag", "proxy")
            put("server", server.host)
            put("server_port", server.port)
            put("uuid", uri.userInfo.orEmpty())
            put("packet_encoding", "xudp")
            params["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }

            val tls = buildTls(params, server.host)
            if (tls.length() > 0) put("tls", tls)

            val transport = buildTransport(params)
            if (transport.length() > 0) put("transport", transport)
        }
    }

    private fun buildTrojanOutbound(server: Server): JSONObject {
        val (uri, params) = parseQueryParams(server.raw)
        return JSONObject().apply {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", server.host)
            put("server_port", server.port)
            put("password", uri.userInfo.orEmpty())

            val tls = buildTls(params.ifEmpty { mapOf("security" to "tls") }, server.host)
            if (tls.length() > 0) put("tls", tls)

            val transport = buildTransport(params)
            if (transport.length() > 0) put("transport", transport)
        }
    }

    private fun buildHysteria2Outbound(server: Server): JSONObject {
        val (uri, params) = parseQueryParams(server.raw)
        return JSONObject().apply {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", server.host)
            put("server_port", server.port)
            put("password", uri.userInfo.orEmpty())
            put("tls", JSONObject().apply {
                put("enabled", true)
                put("server_name", params["sni"] ?: params["peer"] ?: server.host)
                if (params["insecure"] == "1") put("insecure", true)
            })
        }
    }

    private fun buildVmessOutbound(server: Server): JSONObject {
        val j = JSONObject(b64(server.raw.removePrefix("vmess://")))
        val net = j.optString("net", "tcp")
        val tlsEnabled = j.optString("tls") == "tls"
        return JSONObject().apply {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", server.host)
            put("server_port", server.port)
            put("uuid", j.optString("id"))
            put("security", j.optString("scy", "auto"))
            put("alter_id", j.optInt("aid", 0))

            if (tlsEnabled) {
                put("tls", JSONObject().apply {
                    put("enabled", true)
                    put("server_name", j.optString("sni").ifBlank { j.optString("host").ifBlank { server.host } })
                })
            }

            if (net == "ws") {
                put("transport", JSONObject().apply {
                    put("type", "ws")
                    j.optString("path").takeIf { it.isNotBlank() }?.let { put("path", it) }
                    j.optString("host").takeIf { it.isNotBlank() }?.let {
                        put("headers", JSONObject().put("Host", it))
                    }
                })
            }
        }
    }

    private fun buildShadowsocksOutbound(server: Server): JSONObject {
        val body = server.raw.removePrefix("ss://").substringBefore('#').substringBefore('?')
        val (method, password) = if ('@' in body) {
            val decoded = b64(body.substringBefore('@'))
            decoded.substringBefore(':') to decoded.substringAfter(':')
        } else {
            val decoded = b64(body).substringBefore('@')
            decoded.substringBefore(':') to decoded.substringAfter(':')
        }
        return JSONObject().apply {
            put("type", "shadowsocks")
            put("tag", "proxy")
            put("server", server.host)
            put("server_port", server.port)
            put("method", method)
            put("password", password)
        }
    }

    private fun buildTls(params: Map<String, String>, fallbackSni: String): JSONObject {
        val security = params["security"]?.lowercase()
        if (security != "tls" && security != "reality") return JSONObject()

        return JSONObject().apply {
            put("enabled", true)
            put("server_name", params["sni"] ?: params["host"] ?: fallbackSni)

            params["fp"]?.takeIf { it.isNotBlank() }?.let { fp ->
                put("utls", JSONObject().apply {
                    put("enabled", true)
                    put("fingerprint", fp)
                })
            }

            if (security == "reality") {
                val pbk = params["pbk"]
                if (!pbk.isNullOrBlank()) {
                    put("reality", JSONObject().apply {
                        put("enabled", true)
                        put("public_key", pbk)
                        params["sid"]?.takeIf { it.isNotBlank() }?.let { put("short_id", it) }
                    })
                }
            }
        }
    }

    private fun buildTransport(params: Map<String, String>): JSONObject {
        return when (params["type"]?.lowercase()) {
            "ws" -> JSONObject().apply {
                put("type", "ws")
                params["path"]?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                params["host"]?.takeIf { it.isNotBlank() }?.let {
                    put("headers", JSONObject().put("Host", it))
                }
            }
            "grpc" -> JSONObject().apply {
                put("type", "grpc")
                params["serviceName"]?.takeIf { it.isNotBlank() }?.let { put("service_name", it) }
            }
            else -> JSONObject()
        }
    }
}
