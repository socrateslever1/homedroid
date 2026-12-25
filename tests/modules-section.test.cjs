// The single Modules section: lean core, every optional module in one place,
// gating in Kotlin, and no scattered entries on the phone home/settings.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const read = p => fs.readFileSync(p, 'utf8');

const OPTIONAL = ['dock', 'macropads', 'desktop', 'repeater', 'solver', 'ai', 'cluster', 'ddns',
  'domains', 'deploys', 'documents', 'databases', 'firewall', 'diagnostics', 'backup', 'terminal',
  'wol', 'network', 'mcp', 'mail', 'camera', 'applock'];

test('ModulesCore lists every optional module and a minimal core', () => {
  const core = read('app/src/main/java/dev/homedroid/ModulesCore.kt');
  for (const id of OPTIONAL) assert.ok(core.includes(`Module("${id}"`), id);
  assert.match(core, /val CORE = listOf\("server", "store", "online"\)/);
});

test('phone: one Modules section, no scattered home shortcuts', () => {
  const home = read('app/src/main/java/dev/homedroid/MainActivity.kt');
  assert.ok(home.includes('ModulesActivity::class.java'));
  for (const gone of ['DockActivity.open', 'MacroPadActivity.open', 'DiagnosticsActivity::class.java',
    'DashboardActivity.open(this, "ai")', 'DashboardActivity.open(this, "deploys")',
    'DashboardActivity.open(this, "cluster")', 'DashboardActivity.open(this, "camera")']) {
    assert.ok(!home.includes(gone), gone + ' left the home screen');
  }
  const activity = read('app/src/main/java/dev/homedroid/ModulesActivity.kt');
  assert.match(activity, /ModulesCore\.OPTIONAL/);
  assert.match(activity, /setModuleInstalled\(module\.id, true\)/);
  assert.match(activity, /setModuleInstalled\(module\.id, false\)/);
  const manifest = read('app/src/main/AndroidManifest.xml');
  assert.ok(manifest.includes('.ModulesActivity'));
  const ui = read('app/src/main/java/dev/homedroid/MobileUi.kt');
  assert.ok(ui.includes('nav_modules'), 'bottom navigation reaches Modules');
});

test('settings search finds Modules and each module', () => {
  const catalog = read('app/src/main/java/dev/homedroid/OnlineSetupCore.kt');
  assert.ok(catalog.includes('Entry("modules"'));
  for (const id of ['macropads', 'desktop', 'solver', 'cluster', 'ddns', 'domains', 'deploys',
    'documents', 'databases', 'firewall', 'backup', 'wol', 'network', 'mail', 'camera']) {
    assert.ok(catalog.includes(`Entry("module_${id}"`), id);
  }
  const settings = read('app/src/main/java/dev/homedroid/SettingsActivity.kt');
  assert.match(settings, /moduleInstalled\("mcp"\)/);
  assert.match(settings, /moduleInstalled\("applock"\)/);
  assert.match(settings, /moduleInstalled\("terminal"\)/);
});

test('gating is real: services and APIs check the installed module', () => {
  const dash = read('app/src/main/java/dev/homedroid/Dashboard.kt');
  assert.match(dash, /moduleGate\(ModulesCore\.moduleForApi\(seg\)\)/);
  assert.match(dash, /if \(cfg\.moduleInstalled\("ai"\)\)/);
  assert.match(dash, /if \(cfg\.moduleInstalled\("cluster"\)\)/);
  assert.match(dash, /"optional", optional/);
  const services = read('app/src/main/java/dev/homedroid/Services.kt');
  assert.match(services, /moduleInstalled\("terminal"\)/);
  assert.match(services, /moduleInstalled\("domains"\)/);
  assert.match(services, /moduleInstalled\("ai"\)/);
  assert.match(services, /moduleInstalled\("deploys"\)/);
  const lock = read('app/src/main/java/dev/homedroid/AppLock.kt');
  assert.match(lock, /moduleInstalled\("applock"\)/);
});

test('every module has PT-BR and EN name and description', () => {
  const en = read('app/src/main/res/values/strings.xml');
  const pt = read('app/src/main/res/values-pt-rBR/strings.xml');
  for (const id of OPTIONAL) {
    assert.ok(en.includes(`name="module_${id}"`), 'en ' + id);
    assert.ok(en.includes(`name="module_${id}_body"`), 'en body ' + id);
    assert.ok(pt.includes(`name="module_${id}"`), 'pt ' + id);
    assert.ok(pt.includes(`name="module_${id}_body"`), 'pt body ' + id);
  }
});

test('dashboard optional cards install, remove and open installed modules', () => {
  const html = read('app/src/main/assets/dashboard.html');
  assert.ok(html.includes('id="modOptional"'));
  assert.ok(html.includes("data-act=\"${x.kind === 'optional' ? 'installOpt' : 'install'}\""));
  assert.ok(html.includes('removeOpt'));
  assert.ok(html.includes('MODULE_TABS'));
  const mock = read('tests/dashboard-mock/fixtures.cjs');
  assert.ok(mock.includes('optionalInstalled'));
});
