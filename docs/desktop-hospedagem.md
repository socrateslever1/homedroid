# Desktop e hospedagem — o que existe hoje e o plano honesto

## O que o ServerDroid Desktop é hoje

O Desktop (`desktop/`, Rust) é um **companion** do celular: webcam do celular
no PC (câmera virtual no Windows, `v4l2loopback` no Linux, stream MJPEG
local) e MacroPads (botões no celular acionando o computador). Ele conecta
**no celular** (painel na porta 8800); quem hospeda os serviços da loja é o
Android, via Alpine/proot e OCI.

Downloads Windows/Linux/macOS saem na mesma página de
[Releases](https://github.com/socrateslever1/homedroid/releases) do APK,
compilados pelo workflow `desktop.yml` a cada tag `v*`
(`serverdroid-desktop-v<versão>-windows-x86_64.zip`,
`-linux-x86_64.tar.gz`, `-linux-aarch64.tar.gz`, `-macos-universal.tar.gz`).
A versão do Cargo acompanha a versão técnica do ServerDroid. O binário dentro
do arquivo continua se chamando `homedroid-desktop` por compatibilidade.

## Base mínima de hospedagem no PC (2.0.16)

Desde a 2.0.16 o Desktop também gera um **plano de hospedagem Docker** a
partir do mesmo catálogo da loja do celular (`apps.json`). É uma base
funcional mínima e honesta — não é a loja inteira rodando no PC, não tem
painel, atualizador nem Tailscale embutido.

```sh
# 1. Conferir o ambiente (não instala nada, só reporta):
homedroid-desktop host check
#    docker: Docker version …
#    docker compose: Docker Compose version …
#    (no Windows também reporta o WSL2)

# 2. Gerar o plano a partir do catálogo (o apps.json vem no repositório,
#    em app/src/main/assets/apps.json):
homedroid-desktop host plan apps.json --out serverdroid-host
#    ou só alguns:  --apps n8n,seerr

# 3. Revisar serverdroid-host/README-hosting.md e o docker-compose.yml,
#    criar o .env com os segredos pedidos e subir:
cd serverdroid-host && docker compose up -d
```

O que o plano faz, dirigido só pelos dados do catálogo (sem regra por app):

- Serviços que já são **imagem OCI** no catálogo viram serviços Compose com a
  imagem pinada (hoje: **Seerr, Immich e n8n**). Imagem sem pino (`:latest`)
  é recusada.
- **Portas só em `127.0.0.1`** por padrão: nada fica exposto na rede local ou
  na internet sem você editar de propósito. Para acessar de outros aparelhos,
  ponha Tailscale no PC ou use um túnel.
- **Segredos nunca são escritos**: viram variável obrigatória no `.env`
  (`${N8N_SECRET:?...}`), com aviso do que preencher.
- Pastas de dados viram `./data/<app>/...` ao lado do compose; todo valor do
  YAML é escapado.
- O que **não** traduz é listado com o motivo, no terminal e no
  `README-hosting.md` gerado: apps que instalam dentro do Alpine/proot do
  celular (a maioria da loja) e *sidecars* em Alpine (ex.: o valkey do
  Immich, o link do Seerr) ficam de fora — nesses casos o app pode não
  funcionar até o sidecar ser substituído, e o plano avisa. Variáveis que
  apontam para `127.0.0.1` do celular também são sinalizadas: no Compose,
  o nome do serviço irmão é o endereço certo.

### Windows (Docker Desktop + WSL2)

1. Instale o WSL2 (`wsl --install`) e o Docker Desktop com backend WSL2.
   O Docker Desktop tem **licença própria** (grátis para uso pessoal e
   empresas pequenas; confira os termos para o seu caso).
2. Mantenha a pasta do plano **dentro do sistema de arquivos do Linux**
   (ex.: `~/serverdroid-host` no Ubuntu do WSL2), não em `/mnt/c`: bind em
   `/mnt/c` é lento e quebra permissões de arquivo de vários serviços.
3. Rode `host check` e `docker compose up -d` de dentro do WSL2 (ou do
   PowerShell, se a pasta estiver acessível).

### Linux

Instale Docker Engine + plugin Compose da sua distribuição, confira com
`host check` e suba com `docker compose up -d`. Sem root no dia a dia:
adicione seu usuário ao grupo `docker` (isso equivale a root na prática —
só faça em máquina sua).

## O que ele não faz (ainda)

- Não hospeda a loja inteira: apps Alpine/proot não têm equivalente Compose
  ainda, e sidecars em Alpine precisam de substituto OCI.
- Não tem painel, loja, atualizador, backup nem publicação (Tailscale/túnel)
  próprios; acesso remoto continua sendo o que você configurar no PC.
- Não migra dados do celular: as pastas `./data/` começam vazias.
- Não foi testado subindo os serviços de verdade em Windows/WSL2 nesta
  versão; o plano é gerado e validado por testes, o `docker compose up`
  é seu para conferir na sua máquina.

## Plano para hospedar fora do celular (futuro, sem promessa de data)

O caminho continua sendo reaproveitar o que já é portável: catálogo
`apps.json`, drivers de atualização (incluindo os canais assinados
`capitalflow-cloud-stable`/`simplecapital-stable`), Caddy para os frontends
estáticos e OCI/Docker de verdade no lugar do proot. Isso exige, nesta
ordem: (1) receitas OCI ou equivalentes para os apps Alpine e sidecars,
(2) supervisor de processos para Windows/Linux, (3) autenticação e
publicação (Tailscale/HTTPS) equivalentes às do celular e
(4) migração de dados da loja. Até lá, o celular continua sendo o servidor
principal — e o Desktop, companion com uma base de hospedagem inicial.
