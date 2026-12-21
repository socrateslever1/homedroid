// The Android release is independent of Desktop. Never link to an unverified asset.
const repo = 'socrateslever1/homedroid';
const abis = ['arm64-v8a','armeabi-v7a','x86_64','universal'];
export function selectAndroidRelease(releases) {
  const eligible = [];
  for (const release of releases) {
    if (release.draft || !/^v\d+\.\d+\.\d+(?:\.\d+)?(?:-beta)?$/.test(release.tag_name ?? '')) continue;
    const tag = release.tag_name;
    if (tag === 'v2.0.2') continue; // quarantined: identical bytes across ABIs
    const version = tag.slice(1);
    // Assets were renamed serverdroid-* in 2.0.11; older releases keep
    // homedroid-*. Accept either prefix (prefer the new one) so a release
    // published before the workflow rename lands still verifies.
    const base = 'https://github.com/'+repo+'/releases/download/'+tag+'/';
    const find = name => release.assets?.find(a => a.name === name && a.browser_download_url === base+name && a.state !== 'new');
    const apkAssets = abis.map(abi => find('serverdroid-'+version+'-'+abi+'.apk') || find('homedroid-'+version+'-'+abi+'.apk'));
    const sums = find('SHA256SUMS');
    if (apkAssets.some(a => !a) || !sums) continue;
    const digests = apkAssets.map(a=>a.digest).filter(d=>typeof d==='string' && /^sha256:[a-f0-9]{64}$/i.test(d)).map(d=>d.toLowerCase());
    if (new Set(digests).size !== digests.length) continue;
    const desktopPrefix = ['serverdroid','homedroid'].find(p => release.assets?.some(a => a.name.startsWith(p+'-desktop-v'+version+'-')));
    eligible.push({tag,version,desktopPrefix,apk:abis.map((abi,i)=>({abi,url:apkAssets[i].browser_download_url})),checksums:sums.browser_download_url});
  }
  const numbers = x => x.version.split('-')[0].split('.').map(Number);
  eligible.sort((a,b)=>{
    const av=numbers(a),bv=numbers(b);
    for(let i=0;i<4;i++){const d=(bv[i]||0)-(av[i]||0);if(d)return d;}
    return Number(b.version.endsWith('-beta'))-Number(a.version.endsWith('-beta')) === 0 ? 0 : Number(a.version.endsWith('-beta'))-Number(b.version.endsWith('-beta'));
  });
  return eligible[0] ?? null;
}
