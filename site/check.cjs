const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const read = (name) => fs.readFileSync(path.join(__dirname, name), "utf8");
const html = read("index.html");
const ids = [...html.matchAll(/\bid="([^"]+)"/g)].map((match) => match[1]);
assert.equal(new Set(ids).size, ids.length);
function check(ref) {
  if (ref.startsWith("#")) return assert(ids.includes(ref.slice(1)), ref);
  if (/^(https:|data:)/.test(ref)) return;
  assert(fs.existsSync(path.join(__dirname, ref.split("?")[0])), ref);
}
for (const [, ref] of html.matchAll(/(?:src|href)="([^"]+)"/g)) check(ref);
for (const icon of JSON.parse(read("site.webmanifest")).icons) check(icon.src);
for (const file of ["styles.css", "tokens.css", "journey.css"]) {
  for (const [, ref] of read(file).matchAll(/url\(["']?([^"')]+)/g)) check(ref);
}
const download = "https://github.com/yvs1n/ApexDrive/releases/download/latest/ApexDrive.apk";
assert(html.includes(download) && read("../README.md").includes(download));
assert(!html.includes("/download/preview/"));
for (const file of fs.readdirSync(path.join(__dirname, "../docs/screenshots"))) {
  const shot = fs.readFileSync(path.join(__dirname, "assets/screenshots", file));
  assert(shot.equals(fs.readFileSync(path.join(__dirname, "../docs/screenshots", file))), file);
  assert.equal(shot.readUInt32BE(16), 1024);
  assert.equal(shot.readUInt32BE(20), 600);
}
const js = read("app.js");
const tabs = [...html.matchAll(/data-tab="([^"]+)"/g)].map((m) => m[1]);
assert.deepEqual(tabs, ["home", "phone", "maps", "audio", "apps", "settings"]);
const sandbox = {
  document: {
    documentElement: { dataset: {} },
    body: { classList: { contains: () => false } },
    querySelector: (selector) => ([".details", ".groups", "#pin"].includes(selector) ? null : node),
    querySelectorAll: (selector) =>
      selector === "nav button"
        ? tabs.map((tab) => ({ dataset: { tab }, setAttribute() {}, removeAttribute() {} }))
        : [],
    addEventListener() {},
  },
  setInterval() {},
  matchMedia: () => ({ matches: false }),
};
const node = {
  value: 0,
  max: 100,
  classList: { toggle() {} },
  style: {},
  contains: () => false,
  setAttribute() {},
  addEventListener() {},
  parentElement: { style: { setProperty() {} } },
};
vm.createContext(sandbox);
vm.runInContext(read("icons.js"), sandbox);
vm.runInContext(js, sandbox);
new vm.Script(read("journey.js"));
const run = (expr) => vm.runInContext(expr, sandbox);
for (const name of tabs) {
  const markup = run("pages." + name + "()");
  assert(markup.includes("class="), name);
  assert(!markup.includes("undefined"), name);
}
assert.equal(run("adjacentTab(tabs,'home','ArrowLeft')"), "settings");
assert.equal(run("adjacentTab(tabs,'settings','ArrowRight')"), "home");
assert.equal(run("adjacentTab(tabs,'home','Tab')"), null);
assert.equal(run("state.source='FM'; state.frequency=108; tune(1); state.frequency"), 87.5);
assert.equal(run("tune(-1); state.frequency"), 108);
assert.equal(run("state.device=-1; phone()"), "No phone");
assert.equal(run("prefs.units='mph'; state.speed=100; speed()"), 62);
assert.equal(run("prefs.temp='°F'; state.temperature=0; temp()"), "32°F");
assert(!run("state.query='<img>'; appsPage()").includes("<img>"));
console.log("Site assets, six screens, navigation, tuner, phone, units and search passed.");
