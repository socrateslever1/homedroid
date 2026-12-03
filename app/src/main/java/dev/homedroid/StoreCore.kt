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
        "stalwart" to Entry("Rede", "Servidor de e-mail e administração de domínios.", "Configure seu domínio, DNS e contas; o envio depende do provedor.")
    )
    fun entry(id: String): Entry? = entries[id]
    fun matches(query: String, vararg fields: String): Boolean {
        val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val haystack = fields.joinToString(" ").lowercase(Locale.ROOT)
        return words.all { it in haystack }
    }
}
