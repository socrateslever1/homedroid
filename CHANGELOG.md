# Changelog

## 2.0.17 — Loja: atualizar por cima sem desinstalar

- **Causa:** a atualização assinada exigia o serviço ligado e respondendo, não tinha limite total de tempo (um download/conferência pendurado travava a fila da Loja com os botões apagados), não mostrava etapa/tempo e estado de erro/verificação podia virar loop de "Verificar". Restava desinstalar e reinstalar.
- **Correção:** preparar a nova versão ao lado da atual (download, assinatura, SHA-256, extração e validação com o serviço rodando), pausar só aquele serviço com graça, troca atômica de `current`, religar e confirmar a resposta ao vivo; se não responder, rollback automático para a versão anterior. Funciona ligado, parado ou desativado; dados mantidos; pacote já conferido é reaproveitado na retomada.
- **Progresso e erro visíveis:** fases nomeadas PT-BR/EN com fração real e tempo decorrido na Loja e no painel, limites totais (verificação, download/preparo, troca, resposta ao vivo), estado "verificando" vencido vira erro e toda falha mostra o motivo com **Tentar de novo**. Lógica pura em `StoreUpdateCore.kt` com testes JVM e teste funcional do script (preparar/trocar/rollback/retomada/corrupção) em `tests/store-update.test.cjs`.
- [Notas da versão](docs/releases/v2.0.17.md).

## 2.0.16 — Avançado sem root, configuração simplificada

- **Publicar um site (módulo Domínios e túnel):** fluxo guiado num lugar só — escolher pasta `~/www`, serviço da Loja, deploy ou porta local e o alcance (só casa, só meus aparelhos pelo Tailscale, público temporário ou público com domínio), com endereço pronto para copiar e avisos claros antes de publicar. Atalho em Configurações do celular e cartão no painel web.
- **Endereço público temporário (Cloudflare Quick Tunnel):** um toque gera um endereço `trycloudflare.com` sem conta nem token, reaproveitando o `cloudflared` já embarcado. O aviso é explícito: qualquer pessoa com o endereço abre, ele **muda ao reiniciar** e **nunca religa sozinho** depois de reiniciar o aparelho ou parar o servidor. O túnel aponta para um listener loopback do Caddy, então firewall web e registro de acesso valem igual ao domínio nomeado; portas do próprio ServerDroid são recusadas e pastas publicadas não entregam dotfiles (`.env`, `.git`).
- **Modo Servidor em casa:** um toque em Configurações (celular e painel) liga reiniciar serviços ao ligar o aparelho, alertas de saúde — inclusive um alerta quando um serviço ligado cai — e recuperação, mantendo o celular acordado no carregador enquanto o servidor roda. Bateria sem restrição é guiada com o estado real e o diálogo do Android. Desligar restaura exatamente os interruptores de antes; nada fica público.
- **Desktop hospedando (base mínima):** `homedroid-desktop host check` confere Docker/Compose (e WSL2 no Windows) sem instalar nada; `host plan <apps.json>` gera `docker-compose.yml` + guia a partir do catálogo da Loja para os serviços que já são imagem OCI (Seerr, Immich, n8n), portas só em `127.0.0.1`, segredos como variável de `.env`, e lista o que ficou de fora e por quê (apps Alpine/proot e sidecars). Não é a loja inteira no PC ainda — ver `docs/desktop-hospedagem.md`.
- Lógica pura nova em `PublishCore.kt`/`HomeServerCore.kt` com testes JVM, mock e testes Node do painel, i18n PT-BR/EN no app e no painel.
- [Notas da versão](docs/releases/v2.0.16.md).

## 2.0.15 — Seção única de Módulos e núcleo mínimo

- **Critério do dono (25/12/2026):** servidor mais limpo, somente com o que interessa; coisas paralelas instaláveis depois. Núcleo mínimo: servidor, Loja e colocar online (Tailscale). Todo o resto é módulo opcional ou serviço instalável da Loja (CapitalFlow/SimpleCapital/n8n), preservado — **nada removido em definitivo**, quem já usa mantém tudo, remover mantém os dados.
- **Uma única seção Módulos** no app Android (nova aba) e no painel web: cada módulo com instalar/remover, estado (instalado/não instalado/rodando), explicação PT-BR/EN e Abrir quando instalado. Tela inicial sem atalhos soltos de Dock/MacroPads/IA/deploys/cluster/câmera/diagnósticos; painel sem seções separadas (navegação só com o núcleo); buscador de configurações acha "Módulos" e cada módulo.
- **Enxugou mais:** IA/Hermes/rotinas, cluster, DNS dinâmico, domínios e túnel, deploys, documentos, bancos de dados, firewall, diagnósticos, backup e mover, terminal e SSH, Wake on LAN, ferramentas de rede, MCP, configurar e-mail, IPCam e bloqueio do app viraram módulos, junto dos cinco da 2.0.14. Gating real (UI some, serviço não sobe, API 409 sem instalar). Núcleo restante, motivos e candidatos futuros a serviço da Loja em `docs/MODULES.md`.
- [Notas da versão](docs/releases/v2.0.15.md).

What changed in each ServerDroid release, newest first. Each release also has fuller notes in
[`docs/releases`](docs/releases) and on the [releases page](https://github.com/socrateslever1/homedroid/releases).

## 2.0.14 — Núcleo enxuto, módulos preservados e correções de acesso

- **Assistente:** o resumo final confere o estado real do Tailscale (falta entrar na conta mostra o aviso e o botão do link); Continuar não sai da etapa Colocar online sem esperar o Tailscale responder; Pular virou "Pular configuração" com confirmação; "Fazer depois" saiu; Funnel (público) exige confirmação no assistente e em Configurações; aviso "Chave salva neste celular".
- **Configurações:** Colocar online em primeiro lugar, ações em linha que quebra, segmento curto Desligado/Privado/Público com explicação abaixo, Publicar (Tonal) só habilita com o Tailscale conectado, "Configurar Tailscale" unificado no fluxo guiado, Túnel Cloudflare descrito como endereço público avançado.
- **Loja:** cartão com uma frase e "Como configurar" no Gerenciar (sem crases), banner de operação mostra progresso e erro reais, categoria e textos em PT e EN, "Atualizado" como pílula; teste falha se um app do catálogo não tiver entrada.
- **SimpleCapital em outro aparelho:** no modo privado (Só meus aparelhos), o SimpleCapital ganha endereço HTTPS próprio na tailnet (porta 10000, como o CapitalFlow na 8443), continuando só em loopback no celular — nada exposto na rede local nem na internet. Links "Abrir" do painel agora usam o protocolo certo por porta (HTTPS só nos endereços Serve; o resto HTTP no nome/IP).
- **Painel web Colocar online:** não sobrescreve o nome escolhido no assistente, mostra o erro real com link do console DNS do Tailscale, não entra em loop ao criar o endereço e publicar antes de conectar avisa que fica pendente até o login, em vez de falhar em silêncio. Instalações do assistente mostram progresso/erro na tela principal.
- **CapitalFlow no driver assinado comum:** o atualizador próprio foi aposentado; CapitalFlow e SimpleCapital usam o mesmo driver assinado, mantendo canal, domínio de assinatura, nome do pacote e conferência com a produção — sem downgrade e sem quebrar instalações existentes.
- **Módulos opcionais preservados:** Dock, MacroPads, Desktop/webcam, repetidor Wi-Fi e Solver do Prowlarr viram módulos instaláveis (instalação nova começa enxuta; quem já usa mantém tudo; remover mantém os dados). **Nada foi removido em definitivo** — a decisão do que sai é do dono depois de analisar (ver `docs/MODULES.md`).
- **Canal SimpleCapital mais seguro:** só publica commit com o workflow principal (`build-apk.yml`, lint/testes) verde, não qualquer workflow verde.
- [Notas da versão](docs/releases/v2.0.14.md).

## 2.0.13 — Auditoria da loja: Immich e n8n corrigidos

- **Auditoria das imagens OCI da loja** (25/12/2026): todos os pinos conferidos contra as versões estáveis atuais e os avisos de segurança dos projetos. Só o Immich estava defasado/vulnerável; Seerr já estava corrigido e o n8n já tinha subido no PR #17.
- **Immich 3.2.4 → 3.4.3:** a 3.4.3 corrige CVE crítica de execução remota de código via exiftool ao enviar arquivos. Atualização pelo caminho normal da loja, dados preservados (migração de schema na primeira subida, sem volta: backup antes de aplicar). **Immich 4.x registrado como pendente:** mudança grande com migração do Postgres, que precisa de caminho testado antes de trocar o pino.
- **Seerr conferido em 3.5.2** (corrige os avisos de 16/11/2026; estável mais recente), sem troca.
- **n8n 3.7.6 publicado nesta versão** (PR #17): fora das versões afetadas pelos sete avisos de 23/12/2026.
- Testes anti-regressão de piso de segurança para Immich (≥ 3.4.3), Seerr (≥ 3.5.2) e n8n (linha corrigida).
- README e registro da versão publicada atualizados para a 2.0.12.
- [Notas da versão](docs/releases/v2.0.13.md).

## 2.0.12 — Configuração inicial guiada e faxina visual

- **Assistente de configuração inicial na primeira abertura** (pedido do mantenedor, 22/12/2026): boas-vindas ServerDroid — Heitor, nome do servidor (padrão `serverdroid`), colocar online com Tailscale reaproveitando o fluxo de Configurações → Colocar online (colar chave ou entrar pelo link, painel publicado só na tailnet por padrão, ou fazer depois), escolha dos serviços da loja (CapitalFlow, SimpleCapital e n8n sugeridos e marcados — o n8n, com cerca de 650 MB, é exceção intencional e vem marcado mesmo com o aviso de pesado; os demais pesados ficam desmarcados com aviso de tamanho; instalação em segundo plano pela fila existente, sem travar o assistente), permissões essenciais uma a uma com explicação curta (notificações, bateria sem restrição e armazenamento só quando um serviço escolhido precisa) e resumo final com endereço do painel e serviços escolhidos. **Pulável** em qualquer passo, **retomável** de onde parou e refeito quando quiser em Configurações → Sobre → Refazer configuração inicial (também pelo buscador de configurações).
- **Quem já usa não vê o assistente:** ele só aparece em instalação nova sem configuração prévia — atualização por cima, configurações salvas, serviços instalados ou Alpine pronto fazem a abertura ir direto para a tela principal, sem marcar nada por ninguém. Na dúvida, não mostra.
- **Faxina visual** (foco em Configurações e loja, padrão azul-marinho/lime da Dock): Configurações ganha o cartão de destaque de Colocar online e perde os títulos repetidos (Idioma, Central de diagnóstico, Servidor MCP); a loja perde o título em inglês e o cabeçalho duplicado, passa a se chamar Loja, mostra categoria e tamanho em vez da porta, não corta mais o resumo dos serviços com reticências e não vaza mais inglês no português (armazenamento, estado vazio); a tela inicial fica azul-marinho/lime com o servidor ligado; cabeçalhos de seção ganham respiro.
- Assistente inteiro em PT-BR (padrão) e inglês, com a lógica pura em `OnboardingCore.kt` e testes JVM (detecção de instalação nova, retomada, sugestões/pesados, nome).
- README e registro da versão publicada atualizados para a 2.0.11.
- [Notas da versão](docs/releases/v2.0.12.md).

## 2.0.11 — Sem menções ao nome antigo

- **O nome antigo saiu das superfícies visíveis** (ordem do mantenedor, 21/12/2026): aplicativo Android (notificações, mensagens de erro e de permissão, guias do painel), painel web (exemplos de endereço, snippets MCP e de deploy, nome padrão do repetidor Wi-Fi), loja de serviços, Desktop (câmera virtual e MacroPads passam a se chamar ServerDroid), página institucional publicada, README e documentação atual. Os créditos ao projeto original e ao seu autor permanecem, sem o nome antigo.
- **Nome padrão do aparelho no Tailscale agora é `serverdroid`** em instalações novas e nos exemplos. Quem já tem um nome salvo não é migrado: o valor gravado continua valendo, para não derrubar uma conexão Tailscale que já funciona.
- **Artefatos da release renomeados:** a partir desta versão os APKs são `serverdroid-2.0.11-<arquitetura>.apk` e os arquivos do Desktop são `serverdroid-desktop-v2.0.11-<plataforma>`; releases anteriores mantêm os nomes já publicados e o atualizador/página continuam reconhecendo os dois. O binário do Desktop dentro do arquivo continua `homedroid-desktop` (configuração e pareamento já gravados).
- Ficam, por compatibilidade, identificadores já gravados/configurados — alguns ainda visíveis para quem usa terminal ou integrações (comando `homedroid-desktop`, `.homedroid/pipeline.json`, cabeçalho `X-Homedroid-Request`): nome e URLs do repositório, pacote `dev.homedroid`, cabeçalhos de protocolo, caminhos internos (`.homedroid/`, `/usr/local/lib/homedroid`), chaves de preferência e segredos de CI já configurados. Renomeá-los quebraria pareamentos, pipelines e clientes existentes. Histórico (changelog antigo, notas de versões passadas) não foi reescrito.
- Teste anti-regressão novo (`tests/no-homedroid-visible.test.cjs`) falha se o nome antigo voltar a uma superfície visível, com a lista de exceções justificada no próprio teste.
- README e registro da versão publicada atualizados para a 2.0.10.
- [Notas da versão](docs/releases/v2.0.11.md).

## 2.0.10 — Online fácil, SimpleCapital interno e loja enxuta

- **Colocar online num lugar só:** Configurações → Colocar online guia ligar o Tailscale, colar a chave, publicar o painel (Somente na tailnet recomendado; Funnel explicado como público), mostra endereço pronto (nome `.ts.net` + IP `100.x`), aparelhos online e explica o erro de HTTPS/Serve (ativar MagicDNS + HTTPS Certificates no console do Tailscale). **Buscador de configurações** por nome, sem acento, levando à tela certa.
- **SimpleCapital interno pleno:** novo serviço da loja (porta 3006, só loopback), pré-configurado, com guia de configuração assistida e aviso pós-instalação. Atualização automática do Git pelo canal assinado `simplecapital-stable` (publica a cada 15 min quando a `main` do SimpleCapital avança com CI verde; o celular confere/aplica a cada 15 min) — novo driver `signed` reutilizável.
- **CapitalFlow interno:** canal assinado passou de 30 para 15 minutos de agenda; com a checagem do celular a cada 15 minutos, uma atualização de produção chega tipicamente em até ~30–45 minutos (não é instantâneo: depende do deploy de produção, dos quality gates e da publicação do canal).
- **CleanYourTV removido de dentro** do ServerDroid (loja, painel web, página institucional e manifest); o aplicativo/repositório dele não foi tocado.
- Dock noturna em azul-marinho/lime apagado (sem vermelho gritante), configurações da Dock conferidas em PT-BR; Painel de controle e tela de IA em português, sem texto cortado no aviso.
- Desktop Windows/Linux/macOS: formatação do PR #5 absorvida, versão do Cargo alinhada à 2.0.10, downloads no README/página e plano honesto de hospedagem em `docs/desktop-hospedagem.md`.
- Loja passa a 21 aplicativos. README e registro da versão publicada atualizados para a 2.0.9.
- [Notas da versão](docs/releases/v2.0.10.md).

## 2.0.9 — Tela Dock redesenhada e em português

- Redesenho da tela Dock (relógio de descanso): relógio em tamanho proporcional com a linha de marca ServerDroid · Heitor, cartões largos em duas colunas com ícones discretos, cartão do servidor em destaque no verde da marca Heitor (#91EF22) sobre painéis azul-marinho, barras consistentes e nenhum texto cortado com reticências (o detalhe quebra em duas linhas ou a fonte encolhe).
- A tela Dock inteira passa a seguir o idioma do aplicativo — cartões, controles, mostradores e folha de personalização em português brasileiro por padrão, com inglês selecionável. Números usam vírgula decimal em PT-BR (ex.: 8,6 GB de 11 GB).
- README e registro da versão publicada atualizados para 2.0.8.
- [Notas da versão](docs/releases/v2.0.9.md).

## 2.0.8 — Versão Heitor, sem número de edição

- Correção de marca (ordem do mantenedor, 19/12/2026): a edição se chama só **Heitor**. O número de edição saiu do aplicativo, da página oficial, do Desktop, do README e do nome das próximas versões; títulos de versões passadas ficam como histórico.
- Numeração técnica contínua: esta versão é a 2.0.8.
- README e registro da versão publicada atualizados para a 2.0.7.
- [Notas da versão](docs/releases/v2.0.8.md).

## 2.0.7 — Rotinas esperando a IA local e fontes só públicas

- Rotina de IA não falha mais na hora quando o chat ou o Hermes está usando o modelo local: espera a vez por até 5 minutos (registrando no log se desistir), e cada resposta do Hermes passa a ter teto de 1536 tokens para não segurar o modelo por ~10 minutos.
- Fontes web/RSS das rotinas só leem endereços públicos: loopback, rede local e demais faixas não públicas são recusados depois de resolver o nome e em cada redirecionamento (máx. 5 saltos, seguidos manualmente); endereço local já é recusado ao salvar a fonte.
- README e registro da versão publicada atualizados para 2.0.6.
- [Notas da versão](docs/releases/v2.0.7.md).

## 2.0.6 — n8n na loja

- n8n entra no catálogo como aplicativo OCI pré-configurado (imagem oficial fixada, fuso America/Manaus, chave de criptografia gerada pela loja, dados preservados), com categoria Automação, guia de configuração no painel web e aviso de primeiro acesso.
- Loja passa a 20 aplicativos na página institucional; README e registro da versão publicada atualizados para 2.0.5.
- [Notas da versão](docs/releases/v2.0.6.md).

## 2.0.5 — CapitalFlow interno atualizando e página com os aplicativos

- Corrige a atualização do CapitalFlow Cloud interno: o canal assinado publica em agenda e fica atrás da produção, então exigir igualdade exata com a produção impedia quase toda atualização. Agora instala o pacote assinado mais novo que o instalado, sem rebaixar.
- Página institucional lista os 19 aplicativos da loja de serviços, com categoria e descrição, além do CleanYourTV complementar.
- [Notas da versão](docs/releases/v2.0.5.md).

## 2.0.4 — Atualização automática

- Exibe a versão instalada no rótulo Sobre.
- Baixa a atualização verificada e notifica quando pronta, sem instalar automaticamente.
- Verifica a cada 15 minutos com o servidor ativo ou tela principal aberta.
- [Notas da versão](docs/releases/v2.0.4.md).

## 2.0.3 — Correção da distribuição Android

- Corrige testes da loja e traduções.
- Verifica assinatura original e impede distribuição de APKs duplicados.
- [Notas da versão](docs/releases/v2.0.3.md).

## 2.0.2 — Hermes na loja e guia completo

- Hermes Agent ARM64 entrou no catálogo como instalação fixada e persistente no Alpine.
- Serviços de CLI sem endpoint HTTP agora concluem a verificação de instalação corretamente.
- Guia completo de todas as ferramentas, Hermes, Tailscale, Cloudflare Tunnel e publicação online.
- [Notas da versão](docs/releases/v2.0.2.md).

## 2.0.1 — ServerDroid · Versão Heitor 2.0

- Priorização de IP Wi-Fi/LAN sobre CLAT celular (`192.0.0.2`) e aplicação automática de Tailscale HTTPS após login interativo.
- Endurecimento de segurança no Tailscale (`authkey` temporário removido e validação de `tags`).
- ServerDroid Desktop atualizado para Heitor 2.0 (`2.0.1`) com paleta oficial e interface PT-BR/EN.
- [Notas da versão](docs/releases/v2.0.1.md).

## 2.0.0 — ServerDroid · Versão Heitor 2.0

- Agente local e conexão Hermes experimental.
- CapitalFlow: pacote vinculado à release assinada, HTTPS privado via Tailscale e migração da configuração existente.
- [Notas da versão](docs/releases/v2.0.0.md).

## 1.0.1 — ServerDroid · Versão Heitor 1.0 (em preparação)

- Diagnóstico do canal de atualização CapitalFlow e publicação independente.
- Mensagens da loja e indicadores de recursos em português.
- Identificação simplificada da edição.

## 1.0.0 — ServerDroid · Heitor 1.0 (em preparação)

- Nova marca, ícone vetorial, painel web, interface Desktop, ícones principais e homenagem a Heitor. Identificador Android e processo de assinatura preservados.
- [Notas da versão](docs/releases/v1.0.0.md).

## 0.9.9.6 — edição brasileira

- Idioma: descrição curta, português inicial coerente, tradução incremental do painel e da loja, preferência compartilhada e cache separado por idioma.
- Padrões de microtexto, localização e revisão de interface para agentes, com testes de regressão e registro das pendências.

- CapitalFlow Cloud: canal independente de atualizações assinadas, com validação da versão em produção, teste de integridade, troca atômica e recuperação da versão anterior se a verificação HTTP falhar.
- Atualização automática opcional na loja enquanto o servidor está ativo, além da atualização manual.
- Site e histórico de versões atualizados. Testes em aparelho real continuam necessários.

[Notas da versão](docs/releases/v0.9.9.6.md).

## 0.9.9.5 — edição brasileira (em preparação)

- Central de diagnóstico, alertas opcionais de bateria, temperatura, RAM e armazenamento.
- Recuperação limitada de serviços sem resposta e consulta de registros recentes.
- Atualização da documentação, plano de evolução e links da última publicação.

[Notas da versão](docs/releases/v0.9.9.5.md).

## 0.9.9.4 — edição brasileira

- Nome da versão sem sufixo beta, créditos no aplicativo e lista offline de melhorias por categoria.

- CapitalFlow Cloud na loja: frontend empacotado, instalação com hash vinculado ao APK, servidor local Caddy e verificação de funcionamento em Alpine.
- Banco de dados permanece na nuvem; acesso remoto, autenticação e integrações ainda exigem validação em aparelho real.
- CapitalFlow Server integral continua em desenvolvimento.

[Notas da versão](docs/releases/v0.9.9.3-beta.md).

## 0.9.9.2 beta — edição brasileira

- Histórico de versões nativo, disponível offline em Configurações → Sobre.
- Identificação da versão instalada e consulta de alterações anteriores.
- Validação automática das notas de versão incluídas no APK.
- Notificação automática de nova versão e atualizador nativo, com consulta de novidades e instalação mediante ação do usuário.

[Notas da versão](docs/releases/v0.9.9.2-beta.md).

## 0.9.9.1 beta — edição brasileira

- Android 9+, HomeDroid Store com 17 serviços e pesquisa.
- Instalação automática de Navidrome, Radicale, ntfy e Mosquitto; testes em Alpine.
- APKs publicados para ARM64, ARMv7, x86_64 e universal; continuidade da assinatura aprovada.
- CapitalFlow Server em desenvolvimento, ainda não disponível para instalação.
- Desktop ainda não publicado nesta versão.

[Notas da versão](docs/releases/v0.9.9.1-beta.md).

## 0.9.6.9 beta

- **Web hosting:** Caddy defaults to the numeric loopback address `127.0.0.1:2019` for its
  admin API, so startup and reload work on Android devices that cannot resolve `localhost`.
  Existing Caddyfiles keep their contents, and any explicit admin setting still takes precedence.
  Reported in [#44](https://github.com/sudiptacmd/homedroid/issues/44), with the fix started in
  [#45](https://github.com/sudiptacmd/homedroid/pull/45).

See the [0.9.6.9 release notes](docs/releases/v0.9.6.9-beta.md).

## 0.9.6.8 beta

- **Vaultwarden:** a self-hosted Bitwarden-compatible password manager, loopback-only with a
  hashed admin token and a setup guide for HTTPS. Apps can declare `"openable": false`.
  By @juniormichieletto in [#39](https://github.com/sudiptacmd/homedroid/pull/39).
- **Syncthing:** peer-to-peer folder sync with a generated web UI login and telemetry off.
  By @juniormichieletto in [#38](https://github.com/sudiptacmd/homedroid/pull/38).
- **aria2:** a lightweight torrent client that Radarr, Sonarr and Prowlarr connect to.
  By @blackout314 in [#21](https://github.com/sudiptacmd/homedroid/pull/21).
- **Cloudflare solver:** passes Cloudflare checks for Prowlarr with the phone's WebView, off by
  default and loopback-only. By @UjjwalBudha in [#36](https://github.com/sudiptacmd/homedroid/pull/36).
- **Security:** the solver refuses every spelling of a local address and names that resolve to
  one; aria2's RPC listens on this phone only.
- **Website:** the language switcher sits in the top right on phones.

See the [0.9.6.8 release notes](docs/releases/v0.9.6.8-beta.md).

## 0.9.6.6 beta

- **Servers stop restarting in a loop on Android 11 and 12:** where Android's `setsid` forks and
  exits at once, Homedroid now waits with `setsid -w` and stops the real process group.
  Reported in [#31](https://github.com/sudiptacmd/homedroid/issues/31), fixed in
  [#34](https://github.com/sudiptacmd/homedroid/pull/34).
- **32-bit phones can install apps again:** on "TLS: server certificate not trusted", Homedroid
  adds the phone's trusted certificates to Alpine's and retries, then falls back to http (package
  signatures are still checked). Reported in [#28](https://github.com/sudiptacmd/homedroid/issues/28).
- **USB drives show up in Files:** read-only drives and drives missing from Android's storage list
  are now found and labelled "USB drive". Reported in [#24](https://github.com/sudiptacmd/homedroid/issues/24).
- **Website download links only move once a release is built:** no more "Page not found" while
  the APKs are building. Reported in [#33](https://github.com/sudiptacmd/homedroid/issues/33).

See the [0.9.6.6 release notes](docs/releases/v0.9.6.6-beta.md).

## 0.9.6.5 beta

- **Local AI starts on Android 17:** every model crashed in a restart loop with
  `CANNOT LINK EXECUTABLE "/system/bin/setsid": cannot locate symbol "_ZNSt3__113__hash_memoryEPKvm"`,
  because the AI runtime's library path also reached Android's own `setsid`. It now reaches only
  llama.cpp. Reported in [#27](https://github.com/sudiptacmd/homedroid/issues/27).
- **Deleting an app's library takes a typed confirmation:** removing an app or clearing its data
  with "Also delete everything in the library" ticked now shows the folder and every other app
  that uses it, and needs the word "delete" typed, in the Android app and the web dashboard. The
  server refuses the request without it. Prompted by
  [#25](https://github.com/sudiptacmd/homedroid/issues/25).
- **Homedroid Desktop no longer freezes after Unpair:** Unpair deadlocked the companion, so its
  control page stopped updating and the webcam could not connect. The status page also no longer
  waits on camera settings while holding other locks.
- **The Windows 11 virtual camera works:** "Homedroid Camera" now appears to Windows apps and
  delivers 1280x720 at 30 fps in NV12, YUY2 or RGB32. Before, Windows could not activate it, and
  frames could not reach the Frame Server service that hosts it.
- **Dashboard switches are clear in single-colour themes:** off is an outlined track, on a filled
  one.

See the [0.9.6.5 release notes](docs/releases/v0.9.6.5-beta.md).

## 0.9.6.4 beta

- **Installed apps show whether an update is really available:** each app now shows Update
  (highlighted), Up to date or Checking..., or a notice when the check failed, in which case Update
  stays clickable. A new "Check for updates" button rechecks, and "Update all" updates only the
  outdated apps, one by one, within one restart. Works in both the web dashboard and the Android app.
  Contributed by [@juniormichieletto](https://github.com/juniormichieletto) in
  [#22](https://github.com/sudiptacmd/homedroid/pull/22).
- **Tailscale now starts on the phones 0.9.6.2 missed:** on some Android 11+ phones Tailscale still
  crashed at startup with `netmon.New: route ip+net: netlinkrib: permission denied`. The fallback
  added in 0.9.6.2 asked Android to open the same kind of network socket that Android blocks, so it
  failed too. It now asks for the address list without that step, the way Android's own
  `getifaddrs` does. If the fallback ever fails, the Tailscale log now shows why instead of only
  the first error. Phones where Tailscale already worked are unaffected. Reported in
  [#17](https://github.com/sudiptacmd/homedroid/issues/17) and
  [#20](https://github.com/sudiptacmd/homedroid/issues/20); fix by
  [@juniormichieletto](https://github.com/juniormichieletto) in
  [#23](https://github.com/sudiptacmd/homedroid/pull/23).
- **Rebuilding native binaries after a patch change** now starts from a clean copy of the cached
  source, so a changed patch no longer clashes with an older one.

See the [0.9.6.4 release notes](docs/releases/v0.9.6.4-beta.md).

## 0.9.6.2 beta

- **Tailscale starts on more phones:** on some Android 11+ phones (reported on Samsung One UI,
  Android 15) the Tailscale module crashed at startup with
  `netmon.New: route ip+net: netlinkrib: permission denied`, because Android blocks the call that
  lists network interfaces. Tailscale now falls back to a call Android still allows. Phones where
  it already worked are unaffected. Reported in
  [#17](https://github.com/sudiptacmd/homedroid/issues/17).

See the [0.9.6.2 release notes](docs/releases/v0.9.6.2-beta.md).

## 0.9.6.1 beta

- **A calmer sidebar:** the heavy scrollbar on the slim Rail and the sidebar is gone. A soft
  fade on the cut-off edge and a small chevron now show that the menu scrolls.
- **Less empty space on big screens:** the Overview fills wide monitors (the Terminal theme's list
  style used to stop at 820 px), services flow into columns, vitals sit side by side, and content
  is centred instead of hugging the left edge.
- **Fixed:** a stray 1 px page scrollbar on short pages.

See the [0.9.6.1 release notes](docs/releases/v0.9.6.1-beta.md).

## 0.9.6 beta

- **Automated movies and TV:** Prowlarr, Radarr, Sonarr and Jellyseerr (now called Seerr) join
  the app library. Ask for a movie or show and the phone finds it, downloads it with
  qBittorrent and files it in Jellyfin. Homedroid wires the apps together, so there are no API
  keys to copy between them. Sonarr is version 5, Sonarr's test release, because version 4
  can't run on Android. Requested in
  [#15](https://github.com/sudiptacmd/homedroid/issues/15).
- **Know what each module costs:** typical memory and CPU use on every module, in the
  dashboard, the phone app and [the module table in the README](README.md#how-much-memory-and-cpu-each-module-needs).
- **A tighter phone app:** a denser Overview that fits small phones and spreads out on
  tablets, one-row app actions, and less empty space throughout.
- **Fixed:** the web terminal, which didn't open in 0.9.5.
- **Security updates** for the Go libraries inside Caddy, cloudflared and Tailscale.

See the [0.9.6 release notes](docs/releases/v0.9.6-beta.md).

## 0.9.5 beta

- **A redesigned phone app:** Material 3, wallpaper colours on Android 12+, OLED black and
  burn-in protection. The app library and settings have been rebuilt too.
- **A dashboard you can arrange:** six layouts (sidebar, rail, top bar, split, focus and kiosk),
  13 themes, font choices, overview widgets and a Ctrl/Cmd+K command palette. Preferences live
  on the phone and follow you between browsers.
- **Dock mode:** five clock faces, live server tiles, a red night mode and OLED care. Works
  while charging or as Android’s screen saver. Four status widget sizes and a new clock widget.
- **MacroPads + Homedroid Desktop:** custom phone buttons for your computer, plus a wireless
  phone webcam. Linux, Windows and macOS companion downloads below.
- **Hosting from the dashboard:** add your own domain, keep dynamic DNS (DuckDNS or Cloudflare)
  updated, set firewall rules and read request logs. Go, PHP, Bun and Deno join Node.js, Python
  and static deployments. Upload ZIP/tar archives, trigger deploys from CI, run build pipelines
  and roll deployments across load-balanced cluster phones.
- **MCP and databases:** let AI assistants such as Claude, Cursor and VS Code manage the server
  over MCP, with write tools off until you allow them and an on-phone agent that asks before
  it changes anything. Browse SQLite databases with a schema diagram and a SQL console, or use
  the JSON document store.
- **Your own mail server:** install Stalwart from the app catalog and follow the guided setup
  in the dashboard. It lists the DNS records to copy, runs health checks and shows the settings
  for your mail apps. Many home internet providers block port 25, so you may need a relay.
- **Wi-Fi repeater:** the phone hosts a Wi-Fi Direct network and shares its connection through
  a built-in HTTP, SOCKS5 and PAC proxy. Join with a QR code. It is proxy-based, so apps that
  ignore proxy settings will not work.
- **Security and fixes:** PIN/biometric app lock, Keystore-encrypted secrets, DNS install fixes,
  configurable SSH port, a terminal that works with SSH off, and installed-app updates from
  the phone or dashboard.

- **Camera controls and a custom MacroPads look:** zoom, torch, focus, exposure, white balance
  and presets for the PC webcam; backgrounds, fonts and icons for the button deck.

See the [0.9.5 release notes](docs/releases/v0.9.5-beta.md).

## Older releases

- [0.9.4 beta](docs/releases/v0.9.4-beta.md)
- [0.9.3 beta](docs/releases/v0.9.3-beta.md)
- [0.9.2 beta](docs/releases/v0.9.2-beta.md)
- [0.9.1 beta](docs/releases/v0.9.1-beta.md)
- [0.9.0 beta](docs/releases/v0.9.0-beta.md)
- [0.8.5 beta](docs/releases/v0.8.5-beta.md)
- [0.8.4](docs/releases/v0.8.4.md)
- [0.8.3](docs/releases/v0.8.3.md)
- [0.8.1 beta](docs/releases/v0.8.1-beta.md)
- [0.4.1 beta](docs/releases/v0.4.1-beta.md)
