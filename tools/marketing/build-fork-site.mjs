// Build an independent Portuguese landing page and FAQ for the project's GitHub Pages subpath.
// Keep the upstream marketing source and its validation intact. Do not publish its CNAME or
// direct APK links: those assets use a different signing certificate.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { selectAndroidRelease } from './android-release.mjs';
import { renderLanding } from './serverdroid-landing.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const repo = 'socrateslever1/homedroid';
const original = 'https://homedroid.seltiv.com';
const origin = 'https://socrateslever1.github.io/homedroid';
const releases = 'https://github.com/' + repo + '/releases';

const releaseFile = process.argv[3];
const release = selectAndroidRelease(JSON.parse(fs.readFileSync(releaseFile || path.join(root,'tools/marketing/published-android.json'),'utf8')));
const brand = JSON.parse(fs.readFileSync(path.join(root,'app/src/main/assets/brand-release.json'),'utf8'));
const catalog = JSON.parse(fs.readFileSync(path.join(root,'app/src/main/assets/apps.json'),'utf8'));
function localize(html, faq = false, landing = true) {
  let s = html
    .replaceAll(original + '/pt-br/', origin + '/')
    .replaceAll(original + '/img/', origin + '/img/')
    .replaceAll('https://socrateslever1.github.io/homedroid/pt-br/', origin + '/')
    .replaceAll('https://github.com/sudiptacmd/homedroid/releases/download/', releases + '/download/')
    .replaceAll('https://github.com/sudiptacmd/homedroid', 'https://github.com/' + repo)
    .replace(/href="\/pt-br\//g, 'href="/homedroid/')
    .replace(/(?:href|src)="\/(img\/|media\/|styles\.css|main\.js)/g, m => m.replace('="/', '="/homedroid/'))
    .replace(/href="\/faq\/" lang="en"/g, 'href="' + original + '/faq/" lang="en"')
    .replace(/href="\/" lang="en"/g, 'href="' + original + '/" lang="en"')
    .replace(/href="\/">English/g, 'href="' + original + '/">English')
    .replace(/<link rel="alternate" hreflang="x-default"[^>]*>/g, '<link rel="alternate" hreflang="x-default" href="' + origin + (faq ? '/faq/' : '/') + '">')
    .replace(/"isPartOf": \{ "@id": "https:\/\/homedroid\.seltiv\.com\/#website" \}/g, '"isPartOf": { "@id": "' + origin + '/#website" }')
    .replace(/<a class="release-pill" href="#baixar">.*?<\/a>/, '<a class="release-pill" href="#baixar"><span class="status-dot"></span> Edição brasileira</a>')
    .replace(/HOMEDROID \/ [\d.]+ BETA/g, 'HOMEDROID BR')
    .replace(/Português \(Brasil\) · [\d.]+-beta/g, 'Português (Brasil) · Edição brasileira')
    .replace('Inglês é o idioma padrão do app; Português (Brasil) está disponível em Configurações → Idioma.', 'Português (Brasil) é o idioma padrão desta edição; inglês permanece disponível nas configurações.')
    .replace('Inglês é o idioma padrão e fallback; Português (Brasil) é uma opção selecionável.', 'Português (Brasil) é o idioma padrão desta edição; inglês é o idioma alternativo e fallback.')
    .replace('Feito por <a href="https://github.com/sudiptacmd">Sudipta Goswami</a>.', 'Desenvolvedor original: <a href="https://github.com/sudiptacmd">Sudipta Goswami</a> e colaboradores.<br>Desenvolvimento e manutenção da edição brasileira: <strong><a href="https://github.com/socrateslever1">Sócrates Lever</a></strong> · Edição brasileira independente.');
  // Do not promise a particular release asset. GitHub Releases shows exactly the available files.
  s = s.replace(/<p class="fine">Outras versões do APK:[\s\S]*?<\/p>/, '<p class="fine">Escolha ARM64, ARM de 32 bits, x86_64 ou universal na página de versões. Atualize apenas com APKs desta edição, assinados pela mesma chave.</p>')
    .replace(/href="https:\/\/github\.com\/socrateslever1\/homedroid\/releases\/download\/[^"]+"([^>]*>)[\s\S]*?<\/a>/g, 'href="' + releases + '"$1Ver APKs publicados <span aria-hidden="true">↓</span></a>');
  s = s.replaceAll('Android 10 ou superior','Android 9 ou superior').replaceAll('Android 10+','Android 9+');
  if (!faq && landing) {
    const differences = '<section class="wrap section" id="edicao-brasileira"><div class="section-head"><div><span class="eyebrow">HOMEDROID BR</span><h2>Uma evolução independente do projeto original.</h2></div><p>A edição brasileira preserva a base livre do HomeDroid e amplia a experiência de uso como servidor.</p></div><div class="download-section"><h3>O que mudou nesta edição</h3><ul><li>Compatibilidade ampliada para Android 9 ou superior, validada por compilação e testes automatizados.</li><li>Português brasileiro como idioma inicial e localização progressiva da interface.</li><li>HomeDroid Store com pesquisa, verificação de compatibilidade e 19 serviços, incluindo Hermes Agent para ARM64.</li><li>Instalação fixada, atualização local e guia completo de configuração e acesso online.</li><li>Distribuição independente, atualização interna e continuidade da assinatura do APK.</li></ul><p class="fine">CapitalFlow Server integral está em desenvolvimento. A validação em aparelhos físicos permanece necessária.</p><p class="fine">Desenvolvimento original: Sudipta Goswami e colaboradores. Desenvolvimento e manutenção da edição brasileira: Sócrates Lever.</p></div></section>';
    s = s.replace('</main>', differences + '\n</main>');
  }
  if (!faq && landing && release) {
    const section = '<div class="download-section" id="baixar">';
    const start = s.indexOf(section);
    const end = s.indexOf('</section>',start);
    if (start < 0 || end < 0) throw new Error('Missing download section');
    const labels = {'arm64-v8a':'ARM64 · celulares modernos','armeabi-v7a':'ARM de 32 bits','x86_64':'x86_64 · emuladores','universal':'Universal'};
    const downloads = release.apk.map(a => '<a class="button '+(a.abi==='arm64-v8a'?'primary':'')+'" href="'+a.url+'">Baixar APK · '+labels[a.abi]+'</a>').join('\n');
    s = s.slice(0,start) + section + '<span class="eyebrow">ANDROID 9+ · APK ASSINADO</span><h2>HomeDroid '+release.version+'</h2><p>'+(release.apk.length===4 && (['0.9.9.4','0.9.9.5','0.9.9.6'].includes(release.version) || Number(release.version.split('.')[0]) >= 1)?'18 serviços, incluindo CapitalFlow Cloud.':'17 serviços na HomeDroid Store.')+' Instale por cima da edição brasileira anterior, sem desinstalar.</p><div class="actions">'+downloads+'</div><p class="fine"><a href="'+release.checksums+'">Verificação SHA-256</a> · <a href="'+releases+'/tag/'+release.tag+'">Notas da versão</a> · <a href="'+releases+'">Todas as versões</a></p><p class="fine">CapitalFlow Server integral em desenvolvimento. Desktop tem distribuição independente.</p></div>\n' + s.slice(end);
    s = s.replace('Edição brasileira',release.version+' · Android 9+');
  }
  s = s.replace(/(?<![A-Za-z0-9_/-])(?:HomeDroid BR|Homedroid BR|HomeDroid|Homedroid|HOMEDROID BR|HOMEDROID)(?![A-Za-z0-9_./-])/g, 'ServerDroid');
  s = s.replace('base livre do ServerDroid', 'base livre do HomeDroid');
  if (!faq && landing) {
    const released = release?.version === brand.technicalVersion;
    const edition = brand.edition + ' ' + brand.editionVersion + (released ? '' : ' · em preparação');
    s = s.replace('</main>', '<section class="wrap section"><h2>ServerDroid — '+edition+'</h2><p>Um servidor no Android.</p><p>Versão '+edition+'</p></section></main>');
    if (released) s = s.replace('<h2>ServerDroid '+release.version+'</h2>', '<h2>ServerDroid — '+edition+'</h2><p>Versão técnica '+release.version+'</p>');
  }
  return s;
}

const output = process.argv[2];
if (!output) throw new Error('usage: node tools/marketing/build-fork-site.mjs OUTPUT_DIR');
const out = path.resolve(output);
if (out === root || out.startsWith(path.join(root, 'site') + path.sep) || out === path.join(root, 'site')) throw new Error('Choose a staging directory outside upstream site');
fs.mkdirSync(path.join(out, 'faq'), { recursive: true });
fs.mkdirSync(path.join(out, 'guides/serverdroid'), { recursive: true });
const site = path.join(root, 'site');
for (const [from, to, faq] of [['pt-br/index.html', 'index.html', false], ['pt-br/faq/index.html', 'faq/index.html', true]]) {
  const html = faq ? localize(fs.readFileSync(path.join(site, from), 'utf8'), true) : renderLanding(brand, release, catalog);
  if (!html.includes('<html lang="pt-BR">') || !html.includes(origin) || html.includes('github.com/sudiptacmd/homedroid/releases/download/') || html.includes('github.com/sudiptacmd/homedroid')) throw new Error('Invalid fork page: ' + from);
  if (!html.includes('Desenvolvimento e manutenção da edição brasileira:') || !html.includes('Sócrates Lever') || !html.includes('Sudipta Goswami')) throw new Error('Missing fork or original attribution: ' + from);
  if (!faq && !html.includes('id="edicao-brasileira"')) throw new Error('Missing fork differences');
  fs.writeFileSync(path.join(out, to), html);
}
fs.writeFileSync(path.join(out, 'guides/serverdroid/index.html'), localize(fs.readFileSync(path.join(site, 'pt-br/guides/serverdroid/index.html'), 'utf8'), false, false));
for (const file of ['styles.css', 'serverdroid.css', 'img/homedroid-mark.svg', 'img/social-preview.png', 'img/serverdroid-social.svg', 'media/dashboard-desktop.webp', 'media/phone-overview-light.webp']) {
  const target = path.join(out, file);
  fs.mkdirSync(path.dirname(target), {recursive: true});
  fs.copyFileSync(path.join(site, file), target);
}
fs.writeFileSync(path.join(out, 'main.js'), fs.readFileSync(path.join(site, 'main.js'), 'utf8').replaceAll('sudiptacmd/homedroid', repo));
fs.writeFileSync(path.join(out, '.nojekyll'), '');
for (const route of ['index.html', 'faq/index.html', 'guides/serverdroid/index.html']) {
  const html = fs.readFileSync(path.join(out, route), 'utf8');
  for (const match of html.matchAll(/(?:href|src)="\/homedroid\/([^"#?]*)(?:#[^"]*)?"/g)) {
    let file = path.join(out, match[1]);
    if (fs.existsSync(file) && fs.statSync(file).isDirectory()) file = path.join(file, 'index.html');
    if (!fs.existsSync(file)) throw new Error(route + ': missing asset ' + match[1]);
  }
}
console.log('Brazilian fork landing page and FAQ verified: independent release links and Pages subpath.');
