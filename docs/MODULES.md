# Módulos do ServerDroid — núcleo mínimo, tudo o resto instalável

Critério do dono (25/12/2026): servidor mais limpo, somente com o que
interessa; coisas paralelas instaláveis depois. **Nada apagado em
definitivo**: todo recurso fora do núcleo vira módulo opcional ou serviço
instalável da Loja, preservado e funcional. Quem já usa mantém tudo
(atualizar por cima = módulos já instalados); instalação nova começa
enxuta; remover um módulo só para de rodar — dados e ajustes ficam para
reinstalar depois.

## Onde fica: uma única seção "Módulos"

- **App Android**: aba **Módulos** (navegação inferior e atalho na tela
  inicial). Cada módulo com instalar/remover, estado
  (instalado/não instalado/rodando), explicação curta em PT-BR e EN, e
  botão Abrir quando instalado. A tela inicial e Configurações não têm
  mais atalhos soltos desses recursos; o buscador de configurações acha
  "Módulos" e cada módulo pelo nome.
- **Painel web**: seção **Módulos** com núcleo (embutido), módulos
  opcionais e Loja. A navegação lateral só tem o núcleo (Visão geral,
  Módulos, Arquivos, Configurações); as telas dos módulos abrem pelos
  cartões da seção Módulos e, sem o módulo instalado, voltam para ela.
- **Gating real**: sem instalar, a interface some e o serviço não sobe —
  rotas da API respondem 409, daemons não entram no supervisor e
  telas/atalhos do celular não abrem.

## Núcleo mínimo

| Núcleo | Por quê |
|---|---|
| Servidor (supervisor, painel web, arquivos) | É o produto: sem ele não há serviço nem gestão. Arquivos fica porque é como se gerenciam os dados do servidor e da Loja. |
| Loja (catálogo e instalação de serviços) | É o caminho de instalar o resto, incluindo CapitalFlow, SimpleCapital e n8n como serviços instaláveis. |
| Colocar online (Tailscale) | Acesso privado é o uso central do dono; sem ele o servidor fica preso à rede local. |
| Caddy (hospedagem web) | Serve os sites/serviços da Loja e o `~/www`; domínios próprios e túnel são módulo por cima dele. |
| sshd em loopback (processo interno mínimo) | Só escuta em 127.0.0.1 para o terminal interno; acesso SSH/SFTP externo e o terminal só existem com o módulo Terminal e SSH instalado. |
| Atualizador, assistente inicial, idioma/tema, permissões | Infraestrutura do próprio app, não recurso paralelo. |

## Módulos opcionais (instalar/remover na seção única Módulos)

| Módulo | O que é |
|---|---|
| Dock (`dock`) | Relógio de cabeceira, proteção de tela, abrir ao carregar, widget |
| MacroPads (`macropads`) | Deck de botões + editor |
| Desktop e webcam (`desktop`) | Companion de PC + webcam do celular |
| Repetidor Wi-Fi (`repeater`) | Wi-Fi Direct + proxies HTTP/SOCKS5 |
| Solver Prowlarr (`solver`) | Passa checagens Cloudflare para o Prowlarr |
| IA, Hermes e rotinas (`ai`) | Modelos locais, chat/API, agente Hermes e rotinas agendadas |
| Cluster (`cluster`) | Vários celulares pareados como um servidor só |
| DNS dinâmico (`ddns`) | Mantém um nome apontando para o celular |
| Domínios e túnel (`domains`) | Publicar um site (casa, Tailscale, público temporário trycloudflare.com sem conta/token, ou domínio próprio), túnel Cloudflare nomeado e registros de acesso |
| Deploys (`deploys`) | Hospedar projetos do Git/arquivo + hooks de CI |
| Documentos (`documents`) | Banco de documentos JSON embutido |
| Bancos de dados (`databases`) | Explorador SQLite + console SQL |
| Firewall (`firewall`) | Regras de permitir/bloquear para painel e sites |
| Diagnósticos (`diagnostics`) | Central de diagnóstico no app |
| Backup e mover (`backup`) | Exportar apps/dados e mover entre celulares (usa o Cluster) |
| Terminal e SSH (`terminal`) | Terminal web + SSH/SFTP de administração |
| Wake on LAN (`wol`) | Ligar computadores de casa à distância |
| Ferramentas de rede (`network`) | Velocidade, descoberta, DNS, varreduras |
| Servidor MCP (`mcp`) | Assistentes de IA cuidando do celular via MCP |
| Configurar e-mail (`mail`) | Instalação/checagem do serviço de e-mail (o serviço em si é da Loja) |
| IPCam (`camera`) | Câmera, microfone e monitoramento de movimento |
| Bloqueio do app (`applock`) | PIN e biometria no app ServerDroid |

A biblioteca de mídia não é um módulo separado: é dado dos serviços da
Loja (Jellyfin, Immich etc.), preservada ao remover o serviço, como já
era. O serviço de e-mail (Stalwart) também já é da Loja; o módulo é só a
tela de configurar/conferir.

## Candidatos futuros a serviço da Loja (avaliar depois, decisão do dono)

Na linha do CapitalFlow/SimpleCapital/n8n (serviço instalável pela Loja,
fora do APK núcleo), candidatos a avaliar numa próxima rodada — nada
decidido nem removido:

- **IA local/Hermes**: modelo + agente como serviço da Loja (hoje módulo;
  o peso é do modelo baixado, não do APK).
- **Solver Prowlarr**: WebView do celular é o diferencial; avaliar se
  vira serviço acompanhante.
- **Documentos/Bancos de dados**: ferramentas de dados como serviço web
  instalável.
- **Deploys**: pipeline como serviço, mantendo só o supervisor no núcleo.
- **Desktop/MacroPads**: APK companheiro assinado publicado nas releases
  e instalado pela Loja (exige migrar dados privados e o hospedeiro HTTP
  sem quebrar quem já usa).
- **Dock**: idem, companheiro leve de tela de descanso.
- **IPCam**: serviço acompanhante com as permissões de câmera/microfone.

Extrair código do APK núcleo só depois dessa avaliação e da decisão do
dono sobre o que fica e o que sai.
