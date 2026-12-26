<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/logo/serverdroid-logo-dark.svg">
    <img src="docs/logo/serverdroid-logo-light.svg" alt="ServerDroid — Um servidor no Android." width="520">
  </picture>
</p>

# ServerDroid — Heitor

Transforme um celular Android antigo em um servidor doméstico, sem root e sem Termux. Hospede arquivos, serviços, aplicações web, mídia e inteligência artificial na sua própria rede.

[![Versões](https://img.shields.io/github/v/release/socrateslever1/homedroid?include_prereleases&label=vers%C3%A3o&color=2ea043)](https://github.com/socrateslever1/homedroid/releases)
[![Compilação](https://img.shields.io/github/actions/workflow/status/socrateslever1/homedroid/build.yml?branch=main&label=compila%C3%A7%C3%A3o)](https://github.com/socrateslever1/homedroid/actions/workflows/build.yml)
[![GPL-3.0](https://img.shields.io/badge/licen%C3%A7a-GPL--3.0-3ddc84)](LICENSE)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3ddc84)
![Sem root](https://img.shields.io/badge/root-n%C3%A3o%20necess%C3%A1rio-00e5ff)
![PT-BR](https://img.shields.io/badge/idioma-PT--BR-009739)

**[Website oficial](https://socrateslever1.github.io/homedroid/) · [Downloads](https://github.com/socrateslever1/homedroid/releases) · [Histórico de versões](CHANGELOG.md) · [Compilação](#compilação-e-publicação) · [Projeto original](https://github.com/sudiptacmd/homedroid)**

<img src="docs/screenshots/dashboard-overview-dark.png" width="1000" alt="Painel web do ServerDroid com indicadores do servidor e recursos disponíveis">

*Imagens ilustrativas do projeto original; as capturas do painel utilizam dados simulados e não representam medições de desempenho em aparelhos reais.*

## Sobre esta edição

**Versão Heitor** é a edição atual do ServerDroid: agente local, instalação ARM64 do Hermes e correções de acesso privado do CapitalFlow. A edição se chama só Heitor, sem número; a numeração técnica (2.0.17) e a assinatura seguem contínuas.

ServerDroid é um fork independente do projeto original, mantido em `socrateslever1/homedroid`, com foco na experiência em português do Brasil e distribuição própria.

- Português brasileiro como idioma inicial; inglês e idioma do sistema continuam disponíveis nas configurações.
- Configuração inicial guiada na primeira abertura (nome, acesso online, serviços e permissões), pulável e retomável; quem já usa não a vê ao atualizar, e ela pode ser refeita em Configurações.
- Atualizador interno direcionado ao repositório desta edição, incluindo versões beta.
- Histórico de versões offline em Configurações → Sobre, a partir da versão 0.9.9.4.
- Distribuição de produção com certificado de assinatura próprio e permanente.
- Código aberto, com a licença GPL-3.0 e os créditos do projeto original preservados.

A localização ainda é parcial: tela principal, configuração inicial, configurações, navegação, bloqueio do aplicativo e a tela Dock (relógio de descanso) estão disponíveis em português. O painel web, a biblioteca de aplicativos, MacroPads e outras telas ainda podem apresentar conteúdo em inglês.

## Download

**Aviso:** a distribuição 2.0.2 foi retirada. Não desinstale nem tente rebaixar uma instalação mais recente. A página oficial com o APK e os aplicativos disponíveis é https://socrateslever1.github.io/homedroid/

**Versão Android publicada: [2.0.15](https://github.com/socrateslever1/homedroid/releases/tag/v2.0.15) — Android 9+**

| Arquitetura | APK assinado |
| --- | --- |
| ARM64 (celulares modernos) | [Baixar APK](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-2.0.15-arm64-v8a.apk) |
| ARM de 32 bits (celulares antigos) | [Baixar APK](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-2.0.15-armeabi-v7a.apk) |
| x86_64 (emuladores e aparelhos compatíveis) | [Baixar APK](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-2.0.15-x86_64.apk) |
| Universal (todas as arquiteturas incluídas) | [Baixar APK](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-2.0.15-universal.apk) |

[SHA256SUMS](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/SHA256SUMS) · [Todas as versões](https://github.com/socrateslever1/homedroid/releases)

Atualize por cima da instalação desta edição, sem desinstalar. O certificado de produção foi validado contra o APK anterior. A compatibilidade Android 9+ foi validada por compilação e testes automatizados; alguns serviços exigem arquitetura de 64 bits. Testes em aparelhos reais ainda são necessários.

**ServerDroid Store:** 21 serviços, pesquisa e instalação automática com verificação de compatibilidade. O Hermes Agent instala sua CLI ARM64 fixada e conecta à IA local pelo MCP. Navidrome, Radicale, ntfy e Mosquitto tiveram testes de instalação e inicialização em Alpine. [CapitalFlow Cloud e Server](docs/capitalflow-server-pt-br.md): o frontend Cloud foi publicado; o backend integral permanece experimental.

**[Guia completo de uso](site/pt-br/guides/serverdroid/index.html):** configuração de todas as ferramentas, Hermes, Tailscale, Cloudflare Tunnel e publicação online segura.

**Desktop (Windows/Linux/macOS):** arquivos na mesma página de [Releases](https://github.com/socrateslever1/homedroid/releases) — na 2.0.15: `serverdroid-desktop-v2.0.15-windows-x86_64.zip`, `serverdroid-desktop-v2.0.15-linux-x86_64.tar.gz`, `serverdroid-desktop-v2.0.15-linux-aarch64.tar.gz` e `serverdroid-desktop-v2.0.15-macos-universal.tar.gz`.

## Melhorias da edição brasileira

- Android 9+, localização PT-BR, pesquisa e compatibilidade na loja.
- Atualizador nativo e avisos de novas versões.
- Histórico offline e créditos dos desenvolvedores dentro do aplicativo.
- CapitalFlow Cloud publicado; servidor integral não concluído.
- Central de diagnóstico, recuperação opcional e alertas de saúde em preparação para 0.9.9.5.

[Plano de evolução do ServerDroid](docs/roadmap-br.md)

## Principais recursos

| Recurso | Finalidade | Porta padrão |
| --- | --- | --- |
| Painel web | Administração, arquivos, terminal e indicadores | 8800 |
| SSH e SFTP | Acesso remoto e transferência de arquivos | 8022 |
| Caddy | Hospedagem de sites e aplicações web | 8080 |
| Jellyfin | Biblioteca e transmissão de mídia | 8096 |
| Immich | Backup de fotos e vídeos | 2283 |
| qBittorrent / aria2 | Gerenciamento de downloads | 8081 / 6800 |
| Radarr / Sonarr | Organização de filmes e séries | 7878 / 8989 |
| Prowlarr / Jellyseerr | Indexação e solicitações de mídia | 9696 / 5055 |
| Home Assistant | Automação residencial | 8123 |
| Inteligência artificial local | Modelos llama.cpp e API compatível com OpenAI | 8090 |
| AdGuard Home | Filtragem DNS | 3000 / 1053 |
| Vaultwarden | Gerenciador de senhas auto-hospedado | 8000 |
| Syncthing | Sincronização de arquivos entre dispositivos | 8384 |
| Stalwart | Servidor de e-mail | Configurável |
| Navidrome | Streaming de músicas | 4533 |
| Radicale | Calendários e contatos | 5232 |
| ntfy | Notificações privadas | 2586 |
| Mosquitto | Broker MQTT | 1883 |
| n8n | Automação de fluxos | 5678 |
| IPCam | Câmera IP e monitoramento | 8800 |
| MCP | Integração com assistentes, desativada por padrão | 8800 |
| Cluster | Gerenciamento de vários celulares | 8801 |
| Tailscale / Cloudflare Tunnel | Acesso remoto sem encaminhamento de portas | Conforme serviço |

O aplicativo permite habilitar somente os módulos necessários. O consumo de memória e armazenamento depende dos serviços instalados e da carga de trabalho.

**Publicar um site e Servidor em casa (2.0.16):** no módulo Domínios e túnel, um fluxo guiado publica pasta `~/www`, serviço da Loja, deploy ou porta com alcance só casa, só meus aparelhos (Tailscale), público temporário `trycloudflare.com` sem conta nem token (muda ao reiniciar e não religa sozinho) ou público com seu domínio, endereço pronto para copiar. Configurações → Servidor em casa liga num toque reiniciar ao ligar, alertas de saúde e recuperação, com bateria sem restrição guiada. O Desktop ganhou a base mínima de hospedagem fora do celular (`host check`/`host plan` gerando Docker Compose do catálogo da Loja; limites em [docs/desktop-hospedagem.md](docs/desktop-hospedagem.md)).

**Núcleo enxuto + uma única seção Módulos (2.0.15):** o núcleo é servidor, Loja e colocar online (Tailscale); CapitalFlow, SimpleCapital e n8n são serviços instaláveis da Loja. Todo o resto — Dock, MacroPads, Desktop/webcam, repetidor Wi-Fi, Solver Prowlarr, IA/Hermes/rotinas, cluster, DNS dinâmico, domínios e túnel, deploys, documentos, bancos de dados, firewall, diagnósticos, backup e mover, terminal e SSH, Wake on LAN, ferramentas de rede, MCP, configurar e-mail, IPCam e bloqueio do app — é módulo opcional na seção única **Módulos** do app e do painel: instalar/remover num lugar só, estado visível, dados preservados ao remover e serviço parado enquanto não instalado. Quem já usava mantém tudo. Detalhe em [docs/MODULES.md](docs/MODULES.md).


## Estimativas de memória e CPU

Valores aproximados do catálogo original, mantidos na unidade e redação de referência para assegurar consistência com o painel. Não são benchmarks do fork.

| Módulo | RAM (referência) | CPU |
| --- | --- | --- |
| ssh | about 10 MB | Baixo |
| web | 40–60 MB | Baixo |
| tunnel | 30–60 MB | Baixo |
| tailscale | 40–80 MB | Médio |
| camera | 50–120 MB | Médio |
| ai | model size + 0.3–1 GB | Alto |
| hermes-agent | about 250–500 MB idle | Médio |
| wol | under 1 MB | Baixo |
| repeater | 10–30 MB | Médio |
| network | about 5 MB | Baixo |
| jellyfin | 200–450 MB | Alto |
| qbittorrent | 40–150 MB | Médio |
| aria2 | 10–30 MB | Baixo |
| prowlarr | 150–200 MB | Baixo |
| solver | 20–40 MB idle, 100–250 MB while checking | Médio |
| radarr | 180–300 MB | Baixo |
| sonarr | 200–300 MB | Baixo |
| seerr | 190–300 MB | Baixo |
| homeassistant | 300–500 MB | Médio |
| immich | 0.8–1.5 GB | Alto |
| adguard | 40–100 MB | Baixo |
| stalwart | 80–200 MB | Baixo |
| syncthing | 40–150 MB | Médio |
| vaultwarden | 30–90 MB | Baixo |
| navidrome | 50–150 MB | Médio (estimativa) |
| radicale | 30–80 MB | Baixo (estimativa) |
| ntfy | 30–100 MB | Baixo (estimativa) |
| mosquitto | 5–25 MB | Baixo (estimativa) |
| SimpleCapital | 20–60 MB | Baixo (estimativa) |
| n8n | 250–450 MB | Médio (estimativa) |

## Interface

<p>
  <img src="docs/screenshots/phone-main.png" width="210" alt="Tela principal do aplicativo">
  <img src="docs/screenshots/phone-apps.png" width="210" alt="Biblioteca de aplicativos">
  <img src="docs/screenshots/phone-settings.png" width="210" alt="Configurações">
</p>

O ServerDroid oferece temas claro, escuro e preto OLED, bloqueio por PIN ou biometria, painel acessível pelo navegador, modo de relógio de mesa e MacroPads para controlar computadores pareados.

## Como começar

1. Baixe o APK correspondente à arquitetura do aparelho nos links acima.
2. Instale o ServerDroid e abra o aplicativo.
3. Inicie o servidor e copie o endereço do painel, por exemplo, `http://192.168.1.20:8800`.
4. Consulte a senha de acesso ao painel no aplicativo.
5. Nas configurações do Android, permita a execução em segundo plano e revise as restrições de bateria. Em aparelhos Samsung, considere incluir o aplicativo na lista de apps que nunca entram em suspensão.
6. Abra o endereço no navegador de um dispositivo conectado à mesma rede confiável e instale os módulos desejados.

Para acesso SSH, configure primeiro sua chave pública no aplicativo:

```sh
ssh -p 8022 <ip-do-celular>
sftp -P 8022 <ip-do-celular>
```

Para acesso remoto, utilize Tailscale ou um túnel Cloudflare configurado de forma segura. O HTTP local não é criptografado.

## ServerDroid Desktop

O aplicativo complementar permite usar o celular como webcam sem fio e controlar o computador por MacroPads. Há suporte a Linux, Windows e macOS, com limitações específicas de cada plataforma.

- [Manual do Desktop](desktop/README.md)
- [Configuração dos MacroPads](docs/guides/macropads.md)
- [Protocolo Desktop](docs/desktop-protocol.md)

Downloads: [Windows x86_64](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-desktop-v2.0.15-windows-x86_64.zip) · [Linux x86_64](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-desktop-v2.0.15-linux-x86_64.tar.gz) · [Linux aarch64](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-desktop-v2.0.15-linux-aarch64.tar.gz) · [macOS universal](https://github.com/socrateslever1/homedroid/releases/download/v2.0.15/serverdroid-desktop-v2.0.15-macos-universal.tar.gz) (versão publicada 2.0.15). O que o Desktop é — e o plano honesto para hospedar serviços fora do celular — está em [docs/desktop-hospedagem.md](docs/desktop-hospedagem.md).

## Requisitos e cuidados

- Android 9 ou superior; arquitetura de 64 bits recomendada.
- Espaço livre para aplicações e arquivos; módulos mais pesados podem exigir vários gigabytes.
- Rede confiável e alimentação elétrica estável.
- Mantenha o aparelho ventilado e não utilize baterias danificadas ou estufadas.
- Os aplicativos Linux usam Alpine e proot, não um daemon Docker completo.
- Restrições do Android podem interromper processos em segundo plano. O aplicativo não substitui um servidor Linux irrestrito.

## Segurança e atualizações

A edição brasileira preserva a validação de identidade do pacote, versão e certificados de assinatura do APK. O atualizador consulta as Releases de `socrateslever1/homedroid`.

Acesso remoto deve ser protegido por autenticação e, quando apropriado, por túnel criptografado. Preserve a senha do painel e pareie apenas computadores e celulares confiáveis.

A assinatura de produção deve utilizar a mesma chave em todas as versões futuras. As chaves privadas não são incluídas no repositório.

- [Política de assinatura e publicação do fork](docs/fork-release-pt-br.md)
- [Revisão de segurança do projeto original 0.9.0](docs/SECURITY-REVIEW-0.9.0.md)
- [Arquitetura](docs/architecture.svg)

## Compilação e publicação

O projeto utiliza Android SDK, Gradle, JDK e componentes nativos compilados com o NDK e Go. Consulte o ambiente de desenvolvimento do projeto original antes de compilar.

```sh
tools/setup-dev.sh --ndk --go
source tools/dev.sh
native/build-all.sh
./gradlew testDebugUnitTest lintDebug assembleRelease
node --test tests/*.test.cjs
```

Os builds locais sem a chave de produção podem utilizar assinatura de depuração; não são adequados para distribuir atualizações de produção. Consulte a [documentação de assinatura](docs/fork-release-pt-br.md) antes de publicar.

## Documentação e contribuições

- [Localização e idiomas](docs/i18n.md)
- [Como contribuir](CONTRIBUTING.md)
- [Histórico de versões upstream](CHANGELOG.md)
- [Documentação original completa](https://github.com/sudiptacmd/homedroid)
- [Código-fonte deste fork](https://github.com/socrateslever1/homedroid)
- [Acompanhar compilações](https://github.com/socrateslever1/homedroid/actions)

Para relatar problemas, informe a versão do aplicativo, o modelo do celular, a versão do Android e os logs relevantes, sem compartilhar senhas ou tokens.

## Créditos e licença

Projeto original desenvolvido por **Sudipta Goswami** e colaboradores.

**Desenvolvimento e manutenção da edição brasileira: [Sócrates Lever](https://github.com/socrateslever1)** — edição independente com compatibilidade Android 9+, expansão da ServerDroid Store, localização em português e distribuição assinada própria. A autoria do projeto original e as licenças permanecem preservadas.

ServerDroid e ServerDroid Desktop são software livre sob a [GNU General Public License v3.0](LICENSE). Os componentes de terceiros mantêm suas licenças originais, conforme [THIRD_PARTY.md](THIRD_PARTY.md).

**Projeto original:** [sudiptacmd/homedroid](https://github.com/sudiptacmd/homedroid).
