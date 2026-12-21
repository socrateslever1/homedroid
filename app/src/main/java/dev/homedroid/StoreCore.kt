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

    data class Entry(val category: String, val pt: String, val setup: String)
    private val entries = mapOf(
        "jellyfin" to Entry("Mídia", "Servidor privado de filmes, séries e músicas.", "Crie sua conta de administrador e escolha os arquivos de mídia."),
        "immich" to Entry("Fotos", "Backup privado de fotos e vídeos.", "Crie sua primeira conta e conecte o aplicativo Immich no outro aparelho."),
        "syncthing" to Entry("Arquivos", "Sincronize arquivos entre seus dispositivos.", "Pareie os dispositivos e escolha as pastas que deseja sincronizar."),
        "adguard" to Entry("Rede", "Servidor DNS com filtragem de anúncios e rastreadores.", "Use as credenciais geradas e configure o DNS dos dispositivos que deseja proteger."),
        "vaultwarden" to Entry("Segurança", "Servidor privado de senhas compatível com Bitwarden.", "Configure HTTPS confiável e crie sua conta; não exponha senhas por HTTP."),
        "homeassistant" to Entry("Automação", "Central de automação residencial.", "Crie sua conta e adicione os dispositivos da sua casa."),
        "qbittorrent" to Entry("Downloads", "Gerenciador de downloads BitTorrent.", "Use a senha temporária apresentada e altere-a no primeiro acesso."),
        "aria2" to Entry("Downloads", "Serviço de downloads integrado ao servidor.", "Use o segredo RPC gerado para conectar um cliente compatível."),
        "prowlarr" to Entry("Mídia", "Gerenciador de indexadores.", "Cadastre somente os indexadores que você pode utilizar."),
        "radarr" to Entry("Mídia", "Gerenciador de biblioteca de filmes.", "Selecione a biblioteca e configure as fontes autorizadas."),
        "sonarr" to Entry("Mídia", "Gerenciador de biblioteca de séries.", "Selecione a biblioteca e configure as fontes autorizadas."),
        "seerr" to Entry("Mídia", "Gerenciador de solicitações de mídia.", "Conecte as contas e serviços de mídia que você utiliza."),
        "navidrome" to Entry("Música", "Streaming privado de músicas e playlists.", "Crie sua conta de administrador no primeiro acesso, em uma rede confiável. Coloque as músicas na pasta Music da biblioteca compartilhada."),
        "radicale" to Entry("Produtividade", "Calendários e contatos privados via CalDAV e CardDAV.", "Use a conta admin gerada e adicione o endereço do servidor ao cliente de calendário ou contatos. Utilize uma conexão privada ou HTTPS."),
        "ntfy" to Entry("Automação", "Central privada de notificações push.", "Entre com a conta admin gerada; escolha os tópicos e conecte os dispositivos. Não exponha credenciais por HTTP na internet."),
        "mosquitto" to Entry("Automação", "Servidor MQTT para sensores e automação residencial.", "Use o endereço do celular, porta 1883 e a conta admin gerada no cliente MQTT ou Home Assistant. Utilize somente rede confiável ou VPN."),
        "capitalflow-cloud" to Entry("Finanças", "Frontend original do CapitalFlow hospedado no celular, com banco de dados em nuvem.", "Abra no próprio celular. Para outro aparelho, ative Tailscale e HTTPS privado no painel, conecte os dois à mesma rede Tailscale e use o endereço HTTPS exibido. O banco permanece na nuvem; recuperação de senha e integrações precisam de validação da origem."),
        "hermes-agent" to Entry("IA", "Agente local de terminal conectado à ponte privada do ServerDroid.", "Instale, abra Terminal → Alpine Linux e execute `hermes model`. Escolha Custom Endpoint e use MCP → Conectar Hermes para copiar a configuração."),
        "stalwart" to Entry("Rede", "Servidor de e-mail e administração de domínios.", "Configure seu domínio, DNS e contas; o envio depende do provedor."),
        "simplecapital" to Entry("Finanças", "Caderno financeiro do SimpleCapital hospedado no celular, com atualização assinada sem novo APK.", "Abra no próprio celular ou, com o acesso online ligado, dos seus outros aparelhos. Sem conta, os dados ficam no navegador de cada aparelho; entrando na conta CapitalFlow, eles sincronizam. Faça backup pelo próprio SimpleCapital antes de trocar de aparelho."),
        "n8n" to Entry("Automação", "Automação de fluxos com editor visual: conecte aplicativos e serviços, agende tarefas e receba webhooks.", "Crie a conta de dono no primeiro acesso. Webhooks públicos precisam de domínio ou túnel (N8N_WEBHOOK_URL); veja o guia de configuração no painel web.")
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
