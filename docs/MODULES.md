# Módulos do ServerDroid — núcleo enxuto e módulos opcionais preservados

Decisão do dono (25/12/2026): modularizar **sem apagar nada em definitivo**.
Os módulos abaixo continuam preservados e funcionais; depois ele analisa e
decide o que manda embora. Nenhuma remoção definitiva sem decisão dele.

## Núcleo
Servidor, Loja, Colocar online (Tailscale) e os serviços CapitalFlow,
SimpleCapital e n8n.

## Módulos opcionais (instaláveis, dados preservados ao remover)
| Módulo | O que é | Como instalar/ativar |
|---|---|---|
| Dock (`dock`) | Relógio de cabeceira, proteção de tela, abrir ao carregar, widget | Tela inicial → Dock → "Instalar módulo" (quem já usava já tem instalado) |
| MacroPads (`macropads`) | Deck de botões + editor | Tela inicial → MacroPads → "Instalar módulo" |
| Desktop/webcam (`desktop`) | Companion de PC + webcam do celular | Painel web → Desktop; parear o companion |
| Repetidor Wi-Fi (`repeater`) | Wi-Fi Direct + proxies HTTP/SOCKS5 | Painel web → Módulos → Wi-Fi repeater → ligar (instala ao ligar) |
| Solver Prowlarr (`solver`) | Passa checagens Cloudflare p/ Prowlarr | Painel web → Módulos → Cloudflare solver → ligar (instala ao ligar) |

Quem atualiza por cima mantém todos os módulos que já tinha
(`ModulesCore.installed`: configuração anterior = instalado). Instalação
nova começa enxuta e cada módulo é instalado explicitamente. Remover um
módulo só para de rodar; dados e configurações ficam para reinstalar depois.

## Próximo passo (aguardando decisão do dono)
Extrair os módulos opcionais para um APK companheiro assinado publicado nas
releases e instalado pela Loja, tirando o código do APK núcleo. Isso exige
migrar dados privados (Dock/MacroPads) e o hospedeiro HTTP de
Solver/Repetidor/Desktop para o companheiro sem quebrar quem já usa — só
depois da análise e decisão dele sobre o que fica e o que sai.

## Patch de workflow aguardando escopo
`tools/ci/workflows-2.0.14.patch` exige o workflow principal
`build-apk.yml` no canal SimpleCapital. O token atual não tem escopo
`workflow`, então o patch precisa ser aplicado pelo dono/pai (navegador ou
token com escopo) antes da tag da release.
