# ServerDroid Desktop — Heitor

Aplicativo auxiliar leve em Rust (um único binário estático de ~1 MB, sem runtime externo) que conecta o computador ao celular rodando **ServerDroid** (edição brasileira do projeto original):

- **Webcam**: transforma a câmera do celular em webcam no PC. No Windows 11 cria uma câmera virtual nativa (beta), no Linux alimenta um dispositivo `v4l2loopback`, e em qualquer sistema disponibiliza um stream MJPEG em `http://127.0.0.1:8891/stream` para OBS e outros programas.
- **MacroPads**: botões no celular acionam atalhos de teclado, teclas de mídia, digitação de texto, abertura de arquivos/URLs/programas e (se autorizado) comandos no computador.

O computador sempre conecta **no celular** (HTTP na porta `8800`), sem precisar liberar firewall no PC. Para uso fora da rede local, conecte ambos via **Tailscale** e use o IP `100.x.y.z:8800` do celular. O protocolo técnico está em [`docs/desktop-protocol.md`](../docs/desktop-protocol.md).

> Os nomes técnicos do binário (`homedroid-desktop`), da DLL (`homedroid_vcam.dll`), dos cabeçalhos HTTP (`X-Homedroid-Token`) e dos arquivos de configuração são preservados para manter compatibilidade total com versões anteriores e scripts de publicação.

## Instalação

Baixe `serverdroid-desktop-<versao>-<plataforma>` (até a 2.0.10, `homedroid-desktop-<versao>-<plataforma>`; o binário dentro do arquivo continua `homedroid-desktop`) na página de [Releases do ServerDroid](https://github.com/socrateslever1/homedroid/releases) (Windows x86_64, Linux x86_64/aarch64 estático ou macOS universal) e extraia.

No Windows: extraia o `.zip` mantendo `homedroid-desktop.exe` e `homedroid_vcam.dll` na mesma pasta e execute `homedroid-desktop.exe`.

No Linux/macOS:

```sh
tar xf serverdroid-desktop-*-linux-x86_64.tar.gz
./homedroid-desktop
```

Sem argumentos, abre a página local de controle em <http://127.0.0.1:8891> (em PT-BR, com opção EN) para parear o celular, ligar a webcam, ajustar câmera/resolução/fps, autorizar comandos e ver o histórico do MacroPads.

## Pareamento

No celular, abra **MacroPads → Computadores → Parear um computador** (ou **Desktop**) para gerar o código de 6 dígitos (válido por 5 minutos). Depois pareie pela página <http://127.0.0.1:8891> ou via linha de comando:

```sh
homedroid-desktop pair 192.168.80.110 123456    # porta 8800 é o padrão
homedroid-desktop run                           # apenas MacroPads
homedroid-desktop webcam --camera back --size 1280x720 --fps 30 --quality 80 [--mirror]
homedroid-desktop status                        # conexão, fps, latência, câmera virtual
homedroid-desktop unpair                        # remove o pareamento neste PC
```

Configuração (token, endereço e `allowCommands`, falso por padrão):
- Windows: `%APPDATA%\Homedroid\desktop.json`
- Linux/macOS: `~/.config/homedroid-desktop/config.json`

## Câmera virtual no Windows 11 (beta)

Mantenha `homedroid-desktop.exe` e `homedroid_vcam.dll` na mesma pasta e execute **uma única vez em um terminal como Administrador**:

```bat
homedroid-desktop.exe install-camera
homedroid-desktop.exe webcam
```

A câmera virtual aparecerá nos aplicativos do Windows enquanto a webcam estiver ativa (1280×720, 30 fps). No **Windows 10**, use `http://127.0.0.1:8891/stream` no OBS e ative a *Câmera Virtual* do próprio OBS.

## Linux (`v4l2loopback`) e macOS

- **Linux:** instale `v4l2loopback-dkms` e carregue com `sudo modprobe v4l2loopback exclusive_caps=1 card_label="ServerDroid Camera"`. Para MacroPads em Wayland, habilite acesso a `/dev/uinput`.
- **macOS:** use `http://127.0.0.1:8891/stream` no OBS (Câmera Virtual) e conceda permissão de *Acessibilidade* para MacroPads.

## Compilação local (opcional)

Requer Rust (`cargo`) instalado:

```sh
cd desktop
cargo build --release --workspace
```

Os binários finais também são compilados automaticamente pelo GitHub Actions ([`.github/workflows/desktop.yml`](../.github/workflows/desktop.yml)) a cada tag `v*` ou disparo manual (`workflow_dispatch`).
