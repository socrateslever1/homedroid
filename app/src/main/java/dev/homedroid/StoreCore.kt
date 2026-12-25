package dev.homedroid

import java.util.Locale
import kotlin.math.ceil

/** Policy shared by the store and installer. Sizes are estimates, not guarantees. */
object StoreCore {
    const val RESERVE_MIB = 256L
    private val sizePattern = Regex("""^\s*≈?\s*(\d+(?:[.,]\d+)?)\s*(MB|GB)\s*$""", RegexOption.IGNORE_CASE)

    fun estimatedMiB(size: String): Long? {
        val m = sizePattern.matchEntire(size) ?: return null
        val amount = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val mib = amount * if (m.groupValues[2].equals("GB", true)) 1024.0 else 1.0
        return if (mib.isFinite() && mib > 0 && mib < 1_000_000) ceil(mib).toLong() else null
    }

    enum class Block { CPU, SPACE }

    data class Check(val block: Block?, val suggestedMiB: Long) {
        fun message(pt: Boolean): String? = when (block) {
            Block.CPU -> if (pt) "Serviço incompatível com o processador do aparelho." else "Service incompatible with the device CPU."
            Block.SPACE -> if (pt) "Espaço interno insuficiente. Libere pelo menos $suggestedMiB MB no total." else "Not enough internal storage. At least $suggestedMiB MB of free space is recommended."
            null -> null
        }
    }

    fun check(arch: String?, arches: List<String>, size: String, freeMiB: Long): Check {
        val suggested = (estimatedMiB(size) ?: 0L) + RESERVE_MIB
        val block = when {
            arch == null || arch !in setOf("arm64", "arm", "amd64") || (arches.isNotEmpty() && arch !in arches) -> Block.CPU
            freeMiB < suggested -> Block.SPACE
            else -> null
        }
        return Check(block, suggested)
    }

    /** Store copy per app in both languages; [category], [pt] and [setup] are PT-BR. */
    data class Entry(
        val category: String, val pt: String, val setup: String,
        val categoryEn: String, val en: String, val setupEn: String,
    ) {
        fun category(pt: Boolean) = if (pt) category else categoryEn
        fun description(pt: Boolean) = if (pt) this.pt else en
        fun setup(pt: Boolean) = if (pt) setup else setupEn
    }

    /** First sentence of [text], so a card shows a line and the rest waits in the Manage sheet. */
    fun firstSentence(text: String): String {
        val one = plain(text).substringBefore(". ").trim()
        return if (one.isEmpty() || one.endsWith('.')) one else "$one."
    }

    /** Copy for a screen: no code backticks. */
    fun plain(text: String): String = text.replace("`", "")

    /** The Portuguese title/phase word for a job pill, from the job title; generic when unknown. */
    fun jobPhase(title: String?, pt: Boolean): String {
        val t = title.orEmpty().trim().lowercase(Locale.ROOT)
        val phases = listOf(
            listOf("install", "instal") to ("Instalando" to "Installing"),
            listOf("updat", "atualiz") to ("Atualizando" to "Updating"),
            listOf("remov", "uninstall", "delet", "exclu") to ("Removendo" to "Removing"),
            listOf("clear", "limp") to ("Limpando" to "Clearing"),
            listOf("mov") to ("Movendo" to "Moving"),
        )
        for ((prefixes, label) in phases) if (prefixes.any { t.startsWith(it) }) return if (pt) label.first else label.second
        return if (pt) "Em andamento" else "Working"
    }

    private val entries = mapOf(
        "jellyfin" to Entry("Mídia", "Servidor privado de filmes, séries e músicas.", "Crie sua conta de administrador e escolha os arquivos de mídia.",
            "Media", "Private server for movies, shows and music.", "Create your admin account and choose your media files."),
        "immich" to Entry("Fotos", "Backup privado de fotos e vídeos.", "Crie sua primeira conta e conecte o aplicativo Immich no outro aparelho.",
            "Photos", "Private backup for photos and videos.", "Create your first account and connect the Immich app on your other device."),
        "syncthing" to Entry("Arquivos", "Sincronize arquivos entre seus dispositivos.", "Pareie os dispositivos e escolha as pastas que deseja sincronizar.",
            "Files", "Sync files between your devices.", "Pair your devices and choose the folders to sync."),
        "adguard" to Entry("Rede", "Servidor DNS com filtragem de anúncios e rastreadores.", "Use as credenciais geradas e configure o DNS dos dispositivos que deseja proteger.",
            "Network", "DNS server that filters ads and trackers.", "Use the generated credentials and set the DNS of the devices you want to protect."),
        "vaultwarden" to Entry("Segurança", "Servidor privado de senhas compatível com Bitwarden.", "Configure HTTPS confiável e crie sua conta; não exponha senhas por HTTP.",
            "Security", "Private password server compatible with Bitwarden.", "Set up trusted HTTPS and create your account; never expose passwords over HTTP."),
        "homeassistant" to Entry("Automação", "Central de automação residencial.", "Crie sua conta e adicione os dispositivos da sua casa.",
            "Automation", "Home automation hub.", "Create your account and add the devices in your home."),
        "qbittorrent" to Entry("Downloads", "Gerenciador de downloads BitTorrent.", "Use a senha temporária apresentada e altere-a no primeiro acesso.",
            "Downloads", "BitTorrent download manager.", "Use the temporary password shown and change it on first sign-in."),
        "aria2" to Entry("Downloads", "Serviço de downloads integrado ao servidor.", "Use o segredo gerado para conectar um cliente compatível.",
            "Downloads", "Download service built into the server.", "Use the generated secret to connect a compatible client."),
        "prowlarr" to Entry("Mídia", "Gerenciador de indexadores.", "Cadastre somente os indexadores que você pode utilizar.",
            "Media", "Indexer manager.", "Add only the indexers you are allowed to use."),
        "radarr" to Entry("Mídia", "Gerenciador de biblioteca de filmes.", "Selecione a biblioteca e configure as fontes autorizadas.",
            "Media", "Movie library manager.", "Select the library and set up your authorized sources."),
        "sonarr" to Entry("Mídia", "Gerenciador de biblioteca de séries.", "Selecione a biblioteca e configure as fontes autorizadas.",
            "Media", "TV show library manager.", "Select the library and set up your authorized sources."),
        "seerr" to Entry("Mídia", "Gerenciador de solicitações de mídia.", "Conecte as contas e serviços de mídia que você utiliza.",
            "Media", "Media request manager.", "Connect the media accounts and services you use."),
        "navidrome" to Entry("Música", "Streaming privado de músicas e playlists.", "Crie sua conta de administrador no primeiro acesso, em uma rede confiável. Coloque as músicas na pasta Music da biblioteca compartilhada.",
            "Music", "Private music and playlist streaming.", "Create your admin account on first sign-in, on a trusted network. Put your music in the Music folder of the shared library."),
        "radicale" to Entry("Produtividade", "Calendários e contatos privados via CalDAV e CardDAV.", "Use a conta admin gerada e adicione o endereço do servidor ao cliente de calendário ou contatos. Utilize uma conexão privada ou HTTPS.",
            "Productivity", "Private calendars and contacts over CalDAV and CardDAV.", "Use the generated admin account and add the server address to your calendar or contacts app. Use a private connection or HTTPS."),
        "ntfy" to Entry("Automação", "Central privada de notificações push.", "Entre com a conta admin gerada; escolha os tópicos e conecte os dispositivos. Não exponha credenciais por HTTP na internet.",
            "Automation", "Private push notification hub.", "Sign in with the generated admin account, pick your topics and connect your devices. Never expose credentials over HTTP on the internet."),
        "mosquitto" to Entry("Automação", "Servidor MQTT para sensores e automação residencial.", "Use o endereço do celular, porta 1883 e a conta admin gerada no cliente MQTT ou Home Assistant. Utilize somente rede confiável ou VPN.",
            "Automation", "MQTT server for sensors and home automation.", "Use the phone's address, port 1883 and the generated admin account in your MQTT client or Home Assistant. Use only a trusted network or VPN."),
        "capitalflow-cloud" to Entry("Finanças", "Frontend original do CapitalFlow hospedado no celular, com banco de dados em nuvem.", "Abra no próprio celular. Para outro aparelho, ative o Tailscale e o HTTPS privado em Colocar online, conecte os dois à mesma rede e use o endereço HTTPS exibido. O banco permanece na nuvem; recuperação de senha e integrações precisam de validação da origem.",
            "Finance", "Original CapitalFlow front end hosted on this phone, with a cloud database.", "Open it on this phone. For another device, turn on Tailscale and private HTTPS under Put it online, connect both to the same network and use the HTTPS address shown. The database stays in the cloud; password recovery and integrations need origin validation."),
        "hermes-agent" to Entry("IA", "Agente local de terminal conectado à ponte privada do ServerDroid.", "Instale, abra Terminal → Alpine Linux e execute o comando hermes model. Escolha o endpoint personalizado e use MCP → Conectar Hermes para copiar a configuração.",
            "AI", "Local terminal agent connected to the private ServerDroid bridge.", "Install it, open Terminal → Alpine Linux and run the hermes model command. Choose the custom endpoint and use MCP → Connect Hermes to copy the configuration."),
        "stalwart" to Entry("Rede", "Servidor de e-mail e administração de domínios.", "Configure seu domínio, DNS e contas; o envio depende do provedor.",
            "Network", "Mail server and domain administration.", "Set up your domain, DNS and accounts; sending depends on your provider."),
        "simplecapital" to Entry("Finanças", "Caderno financeiro do SimpleCapital hospedado no celular, com atualização assinada sem novo APK.", "Abra no próprio celular ou, com o acesso online ligado, dos seus outros aparelhos. Sem conta, os dados ficam no navegador de cada aparelho; entrando na conta CapitalFlow, eles sincronizam. Faça backup pelo próprio SimpleCapital antes de trocar de aparelho.",
            "Finance", "SimpleCapital finance notebook hosted on this phone, with signed updates and no new APK.", "Open it on this phone or, with online access on, from your other devices. Without an account, data stays in each device's browser; sign in with your CapitalFlow account to sync. Back up from SimpleCapital itself before switching devices."),
        "n8n" to Entry("Automação", "Automação de fluxos com editor visual: conecte aplicativos e serviços, agende tarefas e receba webhooks.", "Crie a conta de dono no primeiro acesso. Webhooks públicos precisam de domínio ou túnel; veja o guia de configuração no painel web.",
            "Automation", "Workflow automation with a visual editor: connect apps and services, schedule tasks and receive webhooks.", "Create the owner account on first sign-in. Public webhooks need a domain or tunnel; see the setup guide in the web dashboard.")
    )
    fun entry(id: String): Entry? = entries[id]

    // Stalwart's launcher intentionally waits for a user-provided domain and bootstrap plan.
    fun requiresMailSetup(id: String, bootstrapExists: Boolean): Boolean =
        id == "stalwart" && !bootstrapExists

    fun healthPath(id: String): String = when (id) {
        "immich" -> "/api/server/ping"
        "jellyfin" -> "/health"
        "aria2" -> "/jsonrpc"
        "ntfy" -> "/v1/health"
        "capitalflow-cloud", "simplecapital" -> "/version.json"
        "n8n" -> "/healthz"
        else -> "/"
    }

    fun healthyHttp(id: String, status: Int): Boolean =
        if (id in setOf("immich", "jellyfin", "aria2", "ntfy", "capitalflow-cloud", "simplecapital", "n8n")) status in 200..299
        else status in 200..399 || status == 401 || status == 403

    val sources = mapOf(
        "jellyfin" to "https://github.com/jellyfin/jellyfin",
        "immich" to "https://github.com/immich-app/immich",
        "syncthing" to "https://github.com/syncthing/syncthing",
        "adguard" to "https://github.com/AdguardTeam/AdGuardHome",
        "vaultwarden" to "https://github.com/dani-garcia/vaultwarden",
        "homeassistant" to "https://github.com/home-assistant/core",
        "qbittorrent" to "https://github.com/qbittorrent/qBittorrent",
        "aria2" to "https://github.com/aria2/aria2",
        "prowlarr" to "https://github.com/Prowlarr/Prowlarr",
        "radarr" to "https://github.com/Radarr/Radarr",
        "sonarr" to "https://github.com/Sonarr/Sonarr",
        "seerr" to "https://github.com/seerr-team/seerr",
        "stalwart" to "https://github.com/stalwartlabs/stalwart",
        "navidrome" to "https://github.com/navidrome/navidrome",
        "radicale" to "https://github.com/Kozea/Radicale",
        "ntfy" to "https://github.com/binwiederhier/ntfy",
        "mosquitto" to "https://github.com/eclipse-mosquitto/mosquitto",
        "capitalflow-cloud" to "https://github.com/socrateslever1/CapitalFlow",
        "hermes-agent" to "https://github.com/NousResearch/hermes-agent",
        "n8n" to "https://github.com/n8n-io/n8n",
        "simplecapital" to "https://github.com/socrateslever1/simplecapital"
    )
    fun credentialFile(id: String): String? = when (id) {
        "radicale" -> "var/lib/radicale/.initial-password"
        "ntfy" -> "var/lib/ntfy/.initial-password"
        "mosquitto" -> "var/lib/homedroid-mqtt/.initial-password"
        else -> null
    }

    fun matches(query: String, vararg fields: String): Boolean {
        val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val haystack = fields.joinToString(" ").lowercase(Locale.ROOT)
        return words.all { it in haystack }
    }
}
