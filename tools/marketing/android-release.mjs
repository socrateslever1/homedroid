// The Android release is independent of Desktop. Never link to an unverified asset.
const repo = 'socrateslever1/homedroid';
const abis = ['arm64-v8a','armeabi-v7a','x86_64','universal'];
export function selectAndroidRelease(releases) {
  const eligible = [];
  for (const release of releases) {
    if (release.draft || !/^v\d+\.\d+\.\d+(?:\.\d+)?(?:-beta)?$/.test(release.tag_name ?? '')) continue;
    const tag = release.tag_name;
    const version = tag.slice(1);
    const names = [...abis.map(abi => 'homedroid-'+version+'-'+abi+'.apk'), 'SHA256SUMS'];
    const base = 'https://github.com/'+repo+'/releases/download/'+tag+'/';
    const files = {};
    for (const name of names) {
      const asset = release.assets?.find(a => a.name === name && a.browser_download_url === base+name && a.state !== 'new');
      if (asset) files[name] = asset.browser_download_url;
    }
    if (Object.keys(files).length !== names.length) continue;
    eligible.push({tag,version,apk:abis.map((abi,i)=>({abi,url:files[names[i]]})),checksums:files.SHA256SUMS});
  }
  const numbers = x => x.version.split('-')[0].split('.').map(Number);
  eligible.sort((a,b)=>{
    const av=numbers(a),bv=numbers(b);
    for(let i=0;i<4;i++){const d=(bv[i]||0)-(av[i]||0);if(d)return d;}
    return Number(b.version.endsWith('-beta'))-Number(a.version.endsWith('-beta')) === 0 ? 0 : Number(a.version.endsWith('-beta'))-Number(b.version.endsWith('-beta'));
  });
  return eligible[0] ?? null;
}
