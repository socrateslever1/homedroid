package dev.homedroid

import java.text.Normalizer
import java.util.Locale

/**
 * Pure logic for the guided "put it online" flow and the settings search:
 * step derivation, Tailscale error classification, ready-to-use addresses and
 * accent-insensitive matching. No Android imports, so JVM tests cover it.
 */
object OnlineSetupCore {
    enum class ServeMode { OFF, TAILNET, FUNNEL }

    fun serveMode(value: String?): ServeMode = when (value?.lowercase(Locale.ROOT)) {
        "tailnet" -> ServeMode.TAILNET
        "funnel" -> ServeMode.FUNNEL
        else -> ServeMode.OFF
    }

    fun serveValue(mode: ServeMode): String = when (mode) {
        ServeMode.OFF -> "off"
        ServeMode.TAILNET -> "tailnet"
        ServeMode.FUNNEL -> "funnel"
    }

    /** Switching to Funnel (public) from anything else needs an explicit, destructive-style confirmation. */
    fun needsFunnelConfirm(chosen: ServeMode, stored: ServeMode): Boolean =
        chosen == ServeMode.FUNNEL && stored != ServeMode.FUNNEL

    /** tailscaled states that still wait for the user to sign in. */
    fun needsLogin(state: String?): Boolean = state == "NeedsLogin" || state == "NeedsMachineAuth"

    /** Where the user is in the guided flow; the UI renders one card per step. */
    enum class Step { ENABLE, LOGIN, PUBLISH, READY }

    /**
     * [state] is tailscaled's BackendState ("Running", "NeedsLogin", ...),
     * [serveError] the last apply error, if any.
     */
    fun step(enabled: Boolean, state: String?, mode: ServeMode, serveError: String?): Step = when {
        !enabled -> Step.ENABLE
        state != "Running" -> Step.LOGIN
        mode == ServeMode.OFF || serveError != null -> Step.PUBLISH
        else -> Step.READY
    }

    enum class Problem { NONE, HTTPS_CERTIFICATES, FUNNEL_DISABLED, AUTH_KEY, NOT_RUNNING, GENERIC }

    /**
     * Classifies tailscaled/CLI failures into something the UI can explain in
     * plain language. The HTTPS case is the one real users hit: Serve fails
     * (including the opaque "zero serverNoiseKey" 500) until HTTPS
     * Certificates are enabled for the tailnet in the admin console.
     */
    fun problem(error: String?): Problem {
        val e = error?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (e.isEmpty()) return Problem.NONE
        return when {
            "servernosekey" in e || "servernoisekey" in e ||
                "error enabling https" in e || "https certificates" in e ||
                "certificates are not enabled" in e || "enable https" in e ||
                ("https" in e && "login.tailscale.com" in e) -> Problem.HTTPS_CERTIFICATES
            "funnel" in e && ("not enabled" in e || "login.tailscale.com" in e || "denied" in e) ->
                Problem.FUNNEL_DISABLED
            "auth key" in e || "authkey" in e || "invalid key" in e || "key expired" in e -> Problem.AUTH_KEY
            "isn't running" in e || "not running" in e || "connection refused" in e -> Problem.NOT_RUNNING
            else -> Problem.GENERIC
        }
    }

    /** Admin-console pages the guided flow links to when a step needs them. */
    const val CONSOLE_DNS = "https://login.tailscale.com/admin/dns"
    const val CONSOLE_KEYS = "https://login.tailscale.com/admin/settings/keys"

    /**
     * The addresses worth showing/copying once connected: the HTTPS dashboard
     * address when publishing, the MagicDNS name and the 100.x address.
     * Never invents a name: only values tailscaled actually reported.
     */
    fun addresses(dnsName: String?, ips: List<String>, mode: ServeMode, running: Boolean): List<String> {
        if (!running) return emptyList()
        val dns = dnsName?.trim()?.trimEnd('.')?.takeIf { it.endsWith(".ts.net") }
        val out = mutableListOf<String>()
        if (dns != null && mode != ServeMode.OFF) out += "https://$dns"
        if (dns != null) out += dns
        ips.firstOrNull { it.startsWith("100.") }?.let { out += it }
        return out.distinct()
    }

    // ---- Settings search --------------------------------------------------------------------

    /** One searchable setting; [keywords] carry PT-BR and EN synonyms. */
    data class Entry(val id: String, val keywords: String)

    val CATALOG = listOf(
        Entry("online", "online colocar na internet acesso remoto publicar painel tailscale serve funnel https endereço"),
        Entry("onboarding", "configuração inicial assistente refazer setup onboarding primeira vez nome do servidor permissões"),
        Entry("tailscale", "tailscale vpn chave auth key nome dispositivo hostname rede privada"),
        Entry("tunnel", "cloudflare tunnel túnel domínio público token"),
        Entry("publish", "publicar site publish endereço temporário trycloudflare quick tunnel pasta www serviço público casa tailscale domínio"),
        Entry("home", "servidor em casa home server bateria sem restrição acordado carregador reiniciar ligar boot alerta caiu"),
        Entry("dns", "dns servidores resolver"),
        Entry("ssh", "ssh porta terminal acesso"),
        Entry("ssh_keys", "ssh chaves autorizadas authorized keys"),
        Entry("password", "senha painel dashboard password login"),
        Entry("language", "idioma linguagem português inglês language"),
        Entry("theme", "tema aparência claro escuro oled cores papel de parede theme"),
        Entry("dock", "dock relógio descanso tela sempre ligada proteção oled standby"),
        Entry("autostart", "iniciar ligar boot inicialização automática autostart"),
        Entry("mcp", "mcp ia agente token inteligência artificial"),
        Entry("ai", "ia inteligência artificial modelo local ai model painel"),
        Entry("lock", "bloqueio pin biometria digital app lock segurança"),
        Entry("background", "bateria segundo plano otimização background battery"),
        Entry("permissions", "permissões permissions android"),
        Entry("storage", "armazenamento arquivos storage pasta"),
        Entry("modules", "módulos modulo modules extras opcionais instalar remover dock macropads desktop repetidor solver ia cluster ddns domínios deploys documentos bancos firewall diagnósticos backup terminal wol rede mcp email câmera bloqueio"),
        Entry("module_macropads", "macropads deck botões pc"),
        Entry("module_desktop", "desktop webcam companion pc câmera virtual"),
        Entry("module_solver", "solver prowlarr cloudflare flaresolverr"),
        Entry("module_cluster", "cluster vários celulares parear phones"),
        Entry("module_ddns", "ddns dns dinâmico dynamic hostname"),
        Entry("module_domains", "domínios domains domínio próprio sites"),
        Entry("module_deploys", "deploys deployments hospedar projeto git"),
        Entry("module_documents", "documentos documents json coleções"),
        Entry("module_databases", "bancos dados databases sqlite sql"),
        Entry("module_firewall", "firewall bloquear permitir regras"),
        Entry("module_backup", "backup exportar mover arquivo apps"),
        Entry("module_wol", "wol wake on lan ligar computador"),
        Entry("module_network", "ferramentas rede network velocidade descoberta"),
        Entry("module_mail", "email e-mail mail correio stalwart"),
        Entry("module_camera", "câmera camera ipcam microfone movimento motion"),
        Entry("updates", "atualização update versão nova apk"),
        Entry("health", "saúde diagnóstico health diagnóstico problemas"),
        Entry("repeater", "repetidor wifi hotspot repeater rede"),
        Entry("web", "hospedagem web sites caddy páginas"),
    )

    /** Accent- and case-insensitive folding so "tunel" finds "túnel". */
    fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /** Entries whose keywords contain every word of [query]; empty query matches nothing. */
    fun search(query: String, catalog: List<Entry> = CATALOG): List<Entry> {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return catalog.filter { entry ->
            val haystack = fold(entry.keywords + " " + entry.id.replace('_', ' '))
            words.all { it in haystack }
        }
    }
}
