const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const read=p=>fs.readFileSync(p,'utf8');
// Ordem do mantenedor (21/12/2026): nenhuma menção ao nome antigo nas
// superfícies visíveis do ServerDroid. Este teste varre essas superfícies e
// falha se o nome voltar. O que resta é só identificador interno já gravado
// ou URL, removido pela allowlist abaixo — cada padrão tem o motivo ao lado.
// Histórico (CHANGELOG antigo, docs/releases passadas, cartões antigos do
// release-history.json) e a fonte upstream do site (site/ em inglês, que não
// é publicada; a página publicada é gerada por tools/marketing) ficam fora.
const ALLOW=[
 // Nome e URLs do repositório e da página (não renomear: quebraria links,
 // atualizador e canais assinados) e o site do projeto original (crédito).
 /https?:\/\/[^\s)"'<>]*homedroid[^\s)"'<>]*/gi,
 /(?:socrateslever1|sudiptacmd)(?:\.github\.io)?\/homedroid/gi,
 /homedroid\.seltiv\.com/gi,
 // Pacote Android, caminhos de código e skills do repositório.
 /dev\.homedroid[.\w]*/g,
 /app\/src\/(?:main|test|androidTest)\/java\/dev\/homedroid\/?/g,
 /\.agents\/skills\/homedroid-[a-z-]+/g,
 // Cabeçalhos de protocolo já falados com clientes/painel/Desktop.
 /[xX]-[Hh]omedroid-[A-Za-z]+/g,
 // Caminhos internos já gravados no aparelho/Alpine e arquivos gerados.
 /\.homedroid[\w./-]*/g,
 /\/usr\/local\/(?:lib|bin)\/homedroid[\w-]*/g,
 /\/mnt\/homedroid/g,
 /var\/lib\/homedroid-mqtt/g,
 /homedroid-(?:mqtt|aria2|stalwart)\b/g,
 /srv\/\.homedroid/g,
 // Chaves de preferência, temas salvos, cookie, alias de chave, wake locks,
 // ações de intent, tipo mDNS, caminho de verificação e snippets do Caddy.
 /homedroid_session(?:_guide)?/g,
 /homedroid-(?:dark|light)\b/g,
 /'homedroid-' \+ legacy/g,
 /homedroid_secrets/g,
 /"homedroid:[a-z]+"/g,
 /_homedroid\._tcp/g,
 /homedroid-verify/g,
 /homedroid-(?:site|log|firewall|balancer|domains)\b/g,
 /@homedroid_(?:denied|unlisted)/g,
 /_homedroid_(?:history|last)/g,
 // Domínios/identificadores criptográficos e de protocolo: trocar quebra a
 // verificação do canal assinado do CapitalFlow, o pareamento do cluster e
 // clientes MCP/FlareSolverr já configurados.
 /HomeDroid CapitalFlow Cloud v1/g,
 /homedroid-pair-v1/g,
 /Homedroid cluster node/g,
 /homedroid-mcp/g,
 /homedroid-webview/g,
 /6\.1\.0-homedroid \(homedroid@android\)/g,
 // Variáveis de ambiente e segredos de CI já configurados — só os nomes
 // reais existentes (enumerados; um HOMEDROID_* novo e visível, como um
 // segredo de deploy, deve falhar aqui e nascer como SERVERDROID_*).
 /HOMEDROID_(?:KEYSTORE(?:_B64|_PASSWORD)?|KEY_(?:ALIAS|PASSWORD)|TERMINAL_TOKEN|STEP|DRY_RUN)\b/g,
 /homedroid-release\.jks/g,
 /-alias homedroid\b/g,
 // Desktop: binário, DLL, câmera COM e pasta de configuração já gravados no
 // computador (pareamento existente depende deles).
 /homedroid-desktop(?:\.exe)?/g,
 /homedroid_vcam(?:\.dll)?/g,
 /HomedroidVirtualCamera/g,
 /CLSID_HOMEDROID_VCAM/g,
 /Homedroid\/desktop\.json/g,
 /homedroid-desktop\/config\.json/g,
 // Artefatos de releases já publicadas (até a 2.0.10) mantêm o nome antigo;
 // a partir da 2.0.11 são serverdroid-*.
 /homedroid-\d+\.\d+\.\d+(?:-beta)?-[a-z0-9_-]+\.apk/g,
 /homedroid-desktop-v\d+\.\d+\.\d+(?:-beta)?-[a-z0-9_.-]+/g,
 /homedroid-desktop-<versao>-<plataforma>/g,
 // Asset da fonte upstream do site; a página publicada usa serverdroid-mark.svg.
 /homedroid-mark(?:-512)?\.(?:svg|png)/g,
 // Leitura de pares antigos no cluster (anunciam o nome antigo via mDNS) e
 // pasta de dados já criada em volume externo.
 /removePrefix\("Homedroid "\)/g,
 /"Homedroid\/\$\{app\.storageFolder\}"/g,
 // Tag de log interna (logcat), não é texto para o usuário.
 /Log\.w\("Homedroid"/g,
 // Id interno da raiz de documentos, subpath do GitHub Pages (nome do
 // repositório) e pasta de configuração do Desktop no Windows.
 /FileRoot\("homedroid"/g,
 /\/homedroid\//g,
 /%APPDATA%\\Homedroid\\/g,
 // Gerador da página: regex que troca a marca antiga e URLs escapadas.
 /HomeDroid BR\|Homedroid BR\|HomeDroid\|Homedroid\|HOMEDROID BR\|HOMEDROID/g,
 /HOMEDROID \\\/ \[\\d\.\]\+ BETA/g,
 /homedroid\\\./g,
 /socrateslever1\\\/homedroid/g,
 /'homedroid'\)\)\+'-desktop-v'/g,
 /\\\/homedroid\\\//g,
 // Nome deste próprio teste anti-regressão.
 /no-homedroid-visible\.test\.cjs/g,
];
function visibleText(s){
 for(const re of ALLOW) s=s.replace(re,'');
 return s;
}
const visible=file=>visibleText(read(file));
function check(file){
 const s=visible(file);
 const m=/homedroid/i.exec(s);
 assert.ok(!m,file+': menção visível ao nome antigo: ...'+(m?s.slice(Math.max(0,m.index-60),m.index+60).replace(/\n/g,' '):''));
}
function walk(dir,exts){
 return fs.readdirSync(dir,{withFileTypes:true}).flatMap(e=>
  e.isDirectory()?walk(path.join(dir,e.name),exts):exts.some(x=>e.name.endsWith(x))?[path.join(dir,e.name)]:[]);
}
test('no old name on visible ServerDroid surfaces',()=>{
 const files=[
  // App Android: strings PT/EN, código (textos), painel, loja e manifest.
  ...walk('app/src/main/res',['.xml']),
  ...walk('app/src/main/java',['.kt']),
  'app/src/main/AndroidManifest.xml',
  'app/src/main/assets/dashboard.html',
  'app/src/main/assets/dashboard-pt-BR.json',
  'app/src/main/assets/apps.json',
  'app/src/main/assets/media-stack.sh',
  // Desktop: UI e textos.
  ...walk('desktop/src',['.rs','.html']),
  'desktop/README.md',
  'desktop/vcam-win/src/lib.rs',
  // Página institucional publicada (fontes que a geram) e guias ServerDroid.
  'tools/marketing/serverdroid-landing.mjs',
  'tools/marketing/build-fork-site.mjs',
  'site/pt-br/index.html',
  'site/pt-br/faq/index.html',
  'site/pt-br/guides/serverdroid/index.html',
  'site/guides/serverdroid/index.html',
  // README, documentação atual e templates do GitHub.
  'README.md','CONTRIBUTING.md','THIRD_PARTY.md','AGENTS.md','CLAUDE.md',
  ...walk('docs',['.md','.svg']).filter(f=>!f.startsWith('docs/releases/')&&!/SECURITY-REVIEW/.test(f)),
  ...walk('.github/ISSUE_TEMPLATE',['.yml']),
 ];
 for(const f of files) check(f);
 // Entrada atual do changelog, do histórico no app e das notas da versão
 // (entradas antigas são histórico e ficam como estão).
 const changelog=read('CHANGELOG.md');
 const current=changelog.slice(0,changelog.indexOf('\n## ',changelog.indexOf('\n## ')+1));
 assert.doesNotMatch(visibleText(current),/homedroid/i,'CHANGELOG atual');
 const brand=JSON.parse(read('app/src/main/assets/brand-release.json'));
 const history=JSON.parse(read('app/src/main/assets/release-history.json'))[0];
 assert.equal(history.version,brand.technicalVersion);
 assert.doesNotMatch(JSON.stringify(history),/homedroid/i,'release-history atual');
 assert.doesNotMatch(visibleText(read('docs/releases/v'+brand.technicalVersion+'.md')),/homedroid/i,'notas da versão atual');
});
test('default Tailscale hostname is serverdroid, saved value is not migrated',()=>{
 const config=read('app/src/main/java/dev/homedroid/Config.kt');
 assert.match(config,/getString\("tailscale_hostname", null\) \?: "serverdroid"/);
 assert.doesNotMatch(config,/tailscale_hostname[^)]*homedroid/i);
 const dash=read('app/src/main/assets/dashboard.html');
 // The web guided flow must not overwrite the hostname chosen in onboarding.
 assert.doesNotMatch(dash,/hostname: 'serverdroid'/);
 assert.match(dash,/body: \{serve: 'tailnet'\}/);
 assert.doesNotMatch(dash,/http:\/\/homedroid[:<]/);
});
