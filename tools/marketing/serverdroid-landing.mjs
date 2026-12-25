const escape = value => String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const icons={
 server:'<rect x="3" y="3" width="18" height="5" rx="2"/><rect x="3" y="10" width="18" height="5" rx="2"/><rect x="3" y="17" width="18" height="5" rx="2"/><path d="M7 5.5h.1M7 12.5h.1M7 19.5h.1M12 5.5h5M12 12.5h5M12 19.5h5"/>',
 apps:'<rect x="3" y="4" width="18" height="16" rx="3"/><path d="M3 9h18M7 6.5h.1M10 6.5h.1M7 13h4v4H7zM14 13h3M14 17h3"/>',
 data:'<ellipse cx="12" cy="5.5" rx="8" ry="3"/><path d="M4 5.5v13c0 4 16 4 16 0v-13M4 12c0 4 16 4 16 0"/>',
 network:'<circle cx="5" cy="12" r="2.5"/><circle cx="19" cy="5" r="2.5"/><circle cx="19" cy="19" r="2.5"/><path d="M7.3 10.8 16.7 6.2M7.3 13.2 16.7 17.8"/>',
 security:'<path d="m12 3 8 3v6c0 5-4 8-8 10-4-2-8-5-8-10V6zM8 12l3 3 5-6"/>',
 refresh:'<path d="M20 8a8 8 0 0 0-14-2L3 9m0-6v6h6M4 16a8 8 0 0 0 14 2l3-3m0 6v-6h-6"/>',
 download:'<path d="M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4"/>',
 phone:'<rect x="6" y="2" width="12" height="20" rx="3"/><path d="M10 18h4"/>'
};
const icon=n=>'<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">'+icons[n]+'</svg>';

// Portuguese store copy, keyed by the catalog id in app/src/main/assets/apps.json.
// The landing test fails when an app ships without an entry here.
const storeCopy={
 'capitalflow-cloud':['Finanças','Frontend original do CapitalFlow hospedado no celular, com atualização assinada sem novo APK.'],
 'simplecapital':['Finanças','Caderno financeiro do SimpleCapital hospedado no celular, com atualização assinada sem novo APK.'],
 'hermes-agent':['IA','Agente local de terminal conectado à ponte privada do ServerDroid.'],
 jellyfin:['Mídia','Servidor privado de filmes, séries e músicas.'],
 immich:['Fotos','Backup privado de fotos e vídeos.'],
 syncthing:['Arquivos','Sincronize arquivos entre seus dispositivos.'],
 adguard:['Rede','Servidor DNS com filtragem de anúncios e rastreadores.'],
 vaultwarden:['Segurança','Servidor privado de senhas compatível com Bitwarden.'],
 homeassistant:['Automação','Central de automação residencial.'],
 qbittorrent:['Downloads','Gerenciador de downloads BitTorrent.'],
 aria2:['Downloads','Serviço de downloads leve integrado ao servidor.'],
 prowlarr:['Mídia','Gerenciador de indexadores para Radarr e Sonarr.'],
 radarr:['Mídia','Gerenciador de biblioteca de filmes.'],
 sonarr:['Mídia','Gerenciador de biblioteca de séries.'],
 seerr:['Mídia','Gerenciador de solicitações de mídia.'],
 navidrome:['Música','Streaming privado de músicas e playlists.'],
 radicale:['Produtividade','Calendários e contatos privados via CalDAV e CardDAV.'],
 ntfy:['Automação','Central privada de notificações push.'],
 mosquitto:['Automação','Servidor MQTT para sensores e automação residencial.'],
 stalwart:['Rede','Servidor de e-mail e administração de domínios.'],
 n8n:['Automação','Automação de fluxos com editor visual, pré-configurada para o celular.']
};
const featured=['capitalflow-cloud','simplecapital','hermes-agent'];

export function renderLanding(brand,release,catalog=[]){
 const origin='https://socrateslever1.github.io/homedroid';
 const github='https://github.com/socrateslever1/homedroid';
 const ready=release && release.version === brand.technicalVersion;
 const edition=escape(brand.edition);
 const labels={'arm64-v8a':['ARM64','Celulares modernos'],'armeabi-v7a':['ARM 32 bits','Aparelhos antigos'],'x86_64':['x86_64','Emuladores compatíveis'],universal:['Universal','Todas as arquiteturas incluídas']};
 const apkLink=a=>'<a class="apk" href="'+escape(a.url)+'">'+icon('download')+'<span><strong>'+labels[a.abi][0]+'</strong><small>'+labels[a.abi][1]+'</small></span><span aria-hidden="true">↓</span></a>';
 const primary=release?.apk.find(a=>a.abi==='arm64-v8a');
 const desktop=release?['windows-x86_64.zip','linux-x86_64.tar.gz','linux-aarch64.tar.gz','macos-universal.tar.gz'].map(suffix=>{const name=(release.desktopPrefix||(release.version.split('.').map(Number).reduce((a,n,i)=>a+n*[10000,100,1][i],0)>=20011?'serverdroid':'homedroid'))+'-desktop-v'+release.version+'-'+suffix;return '<a href="'+github+'/releases/download/v'+release.version+'/'+name+'">'+name+'</a>';}).join(' · '):'';
 const alternatives=release?.apk.filter(a=>a.abi!=='arm64-v8a')||[];
 const apks=primary?apkLink(primary)+(alternatives.length?'<details class="other-apks"><summary>Outras arquiteturas</summary><div class="apks">'+alternatives.map(apkLink).join('')+'</div></details>':''):'<p>Nenhum conjunto de APKs publicado.</p>';
 const ordered=[...catalog].sort((a,b)=>(featured.indexOf(a.id)<0?featured.length:featured.indexOf(a.id))-(featured.indexOf(b.id)<0?featured.length:featured.indexOf(b.id)));
 const appCard=a=>{const copy=storeCopy[a.id];const category=copy?copy[0]:'Serviço';const text=copy?copy[1]:(a.description||'');const arch=a.arches&&a.arches.length===1&&a.arches[0]==='arm64'?' · ARM64':'';return '<article class="app-card'+(featured.includes(a.id)?' featured':'')+'"><span class="app-cat">'+escape(category)+'</span><h3>'+escape(a.name)+'</h3><p>'+escape(text)+'</p><small>'+escape(a.size||'')+arch+'</small></article>';};
 const appsSection=ordered.length?'<section class="wrap section" id="aplicativos"><p class="eyebrow">LOJA DE SERVIÇOS</p><h2>'+ordered.length+' aplicativos prontos para instalar.</h2><p class="section-intro">Instale pelo catálogo integrado do ServerDroid, com verificação de compatibilidade, atualização local e dados preservados. Sem root e sem sair do celular.</p><div class="apps-grid">'+ordered.map(appCard).join('')+'</div></section>':'';
 const features=[['server','Serviços','Execute serviços locais sem root.'],['apps','Aplicativos','Instale apps pelo catálogo integrado.'],['data','Dados','Arquivos, SFTP e biblioteca de mídia.'],['network','Rede','Acesso local e remoto configurável.'],['security','Segurança','Controle de acesso e verificação do APK.'],['refresh','Atualizações','Novas versões pelo atualizador interno.']];
 return '<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#081721"><title>ServerDroid — '+edition+'</title><meta name="description" content="Transforme seu Android em um servidor."><link rel="canonical" href="'+origin+'/"><meta property="og:title" content="ServerDroid"><meta property="og:image" content="'+origin+'/img/serverdroid-social.svg"><link rel="icon" type="image/svg+xml" href="/homedroid/img/serverdroid-mark.svg"><link rel="stylesheet" href="/homedroid/serverdroid.css"></head><body><a class="skip" href="#main">Ir para o conteúdo</a><header class="top"><div class="wrap nav"><a class="brand" href="/homedroid/"><img src="/homedroid/img/serverdroid-mark.svg" alt="" width="40" height="40"><span>Server<b>Droid</b></span></a><nav aria-label="Principal"><a href="/homedroid/guides/serverdroid/">Guia completo</a><a href="#recursos">Recursos</a><a href="#aplicativos">Aplicativos</a><a href="/homedroid/faq/">Ajuda</a><a class="btn small" href="#baixar">Baixar</a></nav></div></header><main id="main"><section class="wrap hero"><div><span class="edition">'+edition+(ready?' · Disponível':' · Nova versão em publicação')+'</span><h1>Seu Android.<br><em>Seu servidor.</em></h1><p class="intro">Hospede aplicativos, arquivos, mídia e serviços no seu próprio celular — do CapitalFlow ao Jellyfin, do backup de fotos ao bloqueio de anúncios. Gerencie tudo pelo painel web.</p><div class="actions"><a class="btn primary" href="#baixar">'+icon('download')+'Baixar APK</a><a class="btn" href="'+github+'">Código-fonte</a></div><div class="tags"><span>Android 9+</span><span>Sem root</span><span>Português brasileiro</span>'+(ordered.length?'<span>'+ordered.length+' serviços na loja</span>':'')+'</div></div><div class="hero-mark"><img src="/homedroid/img/serverdroid-mark.svg" width="360" height="360" alt="Marca ServerDroid"><p>Um servidor no Android.</p></div></section><section class="wrap section" id="recursos"><p class="eyebrow">INFRAESTRUTURA PESSOAL</p><h2>Seu servidor, sob seu controle.</h2><p class="section-intro"><strong>Núcleo enxuto:</strong> servidor, Loja e colocar online (Tailscale). Todo o resto é módulo opcional na seção única <strong>Módulos</strong> do app e do painel — instale só o que interessa, remova sem perder os dados; quem já usa mantém tudo.</p><div class="grid">'+features.map(([i,t,d])=>'<article class="feature">'+icon(i)+'<h3>'+t+'</h3><p>'+d+'</p></article>').join('')+'</div></section>'+appsSection+'<section class="wrap section steps"><div><p class="eyebrow">COMECE EM TRÊS ETAPAS</p><h2>Simples de configurar.</h2></div><ol><li><b>Instale o APK</b><span>Escolha a arquitetura do aparelho.</span></li><li><b>Inicie o servidor</b><span>Ative os serviços desejados.</span></li><li><b>Abra o painel</b><span>Acesse o endereço mostrado no app.</span></li></ol></section><section class="wrap section" id="baixar"><div class="download"><p class="eyebrow">DOWNLOADS OFICIAIS</p><h2>ServerDroid — '+edition+'</h2><p>'+(ready?'Versão técnica '+escape(release.version)+' disponível para baixar.':release?'Versão técnica '+escape(brand.technicalVersion)+' em publicação. Os links abaixo são da última versão disponível, a '+escape(release.version)+'.':'Versões publicadas no GitHub.')+'</p><div class="apks">'+apks+'</div><div class="links">'+(release?'<a href="'+escape(release.checksums)+'">SHA-256</a><a href="'+github+'/releases/tag/'+escape(release.tag)+'">Notas da versão</a>':'')+'<a href="'+github+'/releases">Todas as versões</a></div><p class="fine">Atualize por cima da instalação existente, sem desinstalar. Use somente APKs oficiais desta edição.'+(ordered.length?' O APK já traz a loja com '+ordered.length+' serviços, incluindo CapitalFlow Cloud, SimpleCapital e Hermes Agent.':'')+'</p>'+(desktop?'<p class="fine">Desktop (webcam e MacroPads) '+release.version+': '+desktop+'</p>':'')+'</div></section><section class="wrap section tribute" id="edicao-brasileira"><img src="/homedroid/img/serverdroid-mark.svg" width="72" height="72" alt=""><div><p class="eyebrow">EDIÇÃO '+edition.toUpperCase()+'</p><h2>Versão '+edition+'</h2><p>Uma nova identidade para a evolução independente do projeto original.</p></div></section></main><footer class="wrap foot"><div><strong>ServerDroid</strong><p>Desenvolvimento original: <a href="https://github.com/sudiptacmd">Sudipta Goswami</a> e colaboradores.<br>Desenvolvimento e manutenção da edição brasileira: <a href="https://github.com/socrateslever1">Sócrates Lever</a>.</p></div><nav aria-label="Rodapé"><a href="/homedroid/guides/serverdroid/">Guia completo</a><a href="/homedroid/faq/">Perguntas frequentes</a><a href="'+github+'/blob/main/LICENSE">GPL-3.0</a><a href="'+github+'/blob/main/CHANGELOG.md">Histórico</a></nav></footer></body></html>';
}
