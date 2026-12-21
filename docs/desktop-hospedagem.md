# Desktop e hospedagem — o que existe hoje e o plano honesto

## O que o ServerDroid Desktop é hoje

O Desktop (`desktop/`, Rust) é um **companion** do celular, não um servidor:
webcam do celular no PC (câmera virtual no Windows, `v4l2loopback` no Linux,
stream MJPEG local) e MacroPads (botões no celular acionando o computador).
Ele sempre conecta **no celular** (painel na porta 8800); quem hospeda os
serviços da loja é o Android, via Alpine/proot e OCI.

Downloads Windows/Linux/macOS saem na mesma página de
[Releases](https://github.com/socrateslever1/homedroid/releases) do APK,
compilados pelo workflow `desktop.yml` a cada tag `v*`
(`serverdroid-desktop-v<versão>-windows-x86_64.zip` (até a 2.0.10, `homedroid-desktop-v<versão>-windows-x86_64.zip`),
`-linux-x86_64.tar.gz`, `-linux-aarch64.tar.gz`, `-macos-universal.tar.gz`).
A versão do Cargo acompanha a versão técnica do ServerDroid.

## O que ele não faz (ainda)

- Não hospeda a loja de serviços, não roda Alpine/OCI e não substitui o celular.
- Não publica nada na internet; acesso remoto continua sendo Tailscale/túnel
  configurados no celular (Configurações → Colocar online).

## Plano para hospedar fora do celular (futuro, sem promessa de data)

Quando o ServerDroid for hospedar serviços num PC/servidor, o caminho
previsto é um binário de servidor separado reaproveitando o que já é
portável: catálogo `apps.json`, drivers de atualização (incluindo os canais
assinados `capitalflow-cloud-stable`/`simplecapital-stable`), Caddy para os
frontends estáticos e OCI/Docker de verdade no lugar do proot. Isso exige,
nesta ordem: (1) separar o núcleo de catálogo/atualização do Android,
(2) supervisor de processos para Windows/Linux, (3) autenticação e
publicação (Tailscale/HTTPS) equivalentes às do celular e
(4) migração de dados da loja. Até lá, o celular continua sendo o servidor —
e o Desktop, o companion.
