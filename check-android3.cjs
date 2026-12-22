const {execFileSync, spawn} = require("node:child_process");
const assert = require("node:assert/strict");
const adb = process.env.ADB || "adb";
const serial = process.env.ANDROID_SERIAL || "emulator-5556";
const pkg = "ro.pdm.filmeseriale.android2check";
const activity = pkg + "/ro.pdm.filmeseriale.MainActivity";
const base = "http://127.0.0.1:3304";
const {setTimeout: delay} = require("node:timers/promises");
const user = {username: "android2check" + Date.now(), password: require("node:crypto").randomBytes(12).toString("hex")};
const child = spawn(process.execPath, ["src/index.js"], {
  cwd: require("node:path").join(__dirname, "server"),
  env: {...process.env, JWT_SECRET: require("node:crypto").randomBytes(32).toString("hex")},
  stdio: ["ignore", "pipe", "pipe"]
});
function run(...args) {
  return execFileSync(adb, ["-s", serial, ...args], {encoding: "utf8", timeout: 25000});
}
function call(path, method, data, token) {
  return fetch(base + path, { method, headers: {
    "Content-Type": "application/json", ...(token && {Authorization: "Bearer " + token})
  }, body: data ? JSON.stringify(data) : undefined});
}
function ui() {
  run("shell", "uiautomator", "dump", "/data/local/tmp/android2check.xml");
  return run("shell", "cat", "/data/local/tmp/android2check.xml");
}
function tap(node) {
  const match = node?.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);
  assert.ok(match, "Missing control");
  const [x1,y1,x2,y2] = match.slice(1).map(Number);
  run("shell", "input", "tap", String(Math.round((x1+x2)/2)), String(Math.round((y1+y2)/2)));
}
function tapText(label) {
  tap(ui().match(/<node [^>]+>/g)?.find(node => node.includes('text="' + label + '"')));
}
async function waitFor(get, matches, label, timeout = 35000) {
  const until = Date.now() + timeout;
  do {
    const value = get();
    if (matches(value)) return value;
    await delay(800);
  } while (Date.now() < until);
  throw new Error("Timeout: " + label);
}
let changedNetwork = false;
let installed = false;
let changedSensor = false;
const fixture = require("node:path").join(__dirname, "android2-migration-fixture.apk");
const updated = require("node:path").join(__dirname, "app/build/outputs/apk/debug/app-debug.apk");
function swipeUp() { run("shell", "input", "swipe", "350", "1080", "350", "570", "325"); }
function findNode(xml, label) {
  return xml.match(/<node [^>]+>/g)?.find(node => node.includes('text="' + label + '"'));
}
function tapVisible(label) {
  let node;
  for (let i=0; i<5; i++) {
    node = findNode(ui(), label);
    if (node) return tap(node);
    swipeUp();
  }
  throw new Error("Missing button: " + label);
}
(async () => {
  await new Promise((resolve,reject) => {
    child.stdout.once("data", resolve);
    child.once("error", reject);
    child.once("exit", code => reject(new Error("Server exited: " + code)));
  });
  const signUp = await call("/api/auth/signup", "POST", user);
  assert.ok(signUp.ok);
  const {token} = await signUp.json();
  const films = await (await call("/api/films", "GET", null, token)).json();
  const item = films.find(film => film.title === "Interstellar");
  assert.ok(item);
  run("install", "-r", fixture);
  installed = true;
  run("shell", "pm", "grant", pkg, "android.permission.POST_NOTIFICATIONS");
  run("shell", "am", "start", "-W", "-n", activity);
  const login = await waitFor(ui, x => x.includes('text="Autentificare"'), "login form");
  const inputs = login.match(/<node [^>]+>/g).filter(node => node.includes('class="android.widget.EditText"'));
  tap(inputs[0]);
  run("shell", "input", "text", user.username);
  tap(inputs[1]);
  run("shell", "input", "text", user.password);
  run("shell", "input", "keyevent", "4");
  tapText("Autentificare");
  await waitFor(ui, x => x.includes("Interstellar") && x.includes("Sincronizare terminat"), "Room v1 populated");
  changedNetwork = true;
  run("shell", "cmd", "connectivity", "airplane-mode", "enable");
  run("shell", "svc", "wifi", "disable");
  await waitFor(ui, x => x.includes("Offline"), "offline before upgrade");
  run("install", "-r", updated);
  run("shell", "am", "start", "-W", "-n", activity);
  await waitFor(ui, x => x.includes("Offline") && x.includes("Interstellar") && x.includes(user.username),
    "Room v1 migrated offline");
  console.log("Android2 → Android3: cached films and restored session survive offline upgrade");
  run("shell", "cmd", "connectivity", "airplane-mode", "disable"); run("shell", "svc", "wifi", "enable");
  changedNetwork = false;
  await waitFor(ui, x => x.includes('text="Online"'), "connection restored");
  run("shell", "pm", "grant", pkg, "android.permission.ACCESS_COARSE_LOCATION");
  run("shell", "pm", "grant", pkg, "android.permission.ACCESS_FINE_LOCATION");
  run("emu", "sensor", "set", "proximity", "1");
  changedSensor = true;
  tapText("Interstellar");
  tapVisible("Folosește locația telefonului");
  for (let attempt=0;attempt<5;attempt++){
    run("emu", "geo", "fix", "23.58480", "46.76925");
    await delay(350);
  }
  await waitFor(ui, x => x.includes("46.76925") && x.includes("23.58480"), "GPS coordinates in edit form");
  console.log("Simulated GPS point from Cluj captured");
  run("emu", "sensor", "set", "proximity", "0");
  await waitFor(ui, x => x.includes("Locație ascunsă") && !x.includes("46.76925"), "near hides coordinates");
  run("emu", "sensor", "set", "proximity", "1");
  await waitFor(ui, x => x.includes("Proximitate: departe") && x.includes("46.76925"), "far shows coordinates");
  console.log("Proximity sensor hides and restores location section");
  tapVisible("Arată pe hartă");
  const map = await waitFor(ui, x => x.includes("OpenStreetMap") && (
    x.includes("pinul locației") ||
    x.includes("Attribution") || x.includes("Harta nu s-a putut încărca")
  ), "embedded map response", 40000);
  assert.ok(!map.includes("Harta nu s-a putut încărca"), "OpenStreetMap did not load");
  console.log("OpenStreetMap map controls loaded in the Android dialog");
  const shot = require("node:path").join(__dirname, "android3-screen.png");
  run("shell", "screencap", "-p", "/data/local/tmp/android3.png");
  run("pull", "/data/local/tmp/android3.png", shot);
  tapText("Închide");
  tapVisible("Salvează");
  await waitFor(ui, x => x.includes('text="Filme și seriale"') && x.includes("Interstellar"), "return to catalog");
  const remote = await (await call("/api/films/" + item._id, "GET", null, token)).json();
  assert.ok(Math.abs(remote.location.latitude - 46.76925) < 0.00002);
  assert.ok(Math.abs(remote.location.longitude - 23.58480) < 0.00002);
  tapText("Interstellar");
  for(let i=0; i<2; i++) swipeUp();
  await waitFor(ui, x => x.includes("46.76925") && x.includes("23.58480"), "reopened location");
  console.log("Coordinates persisted through REST and were shown when reopening the film");
})().catch(error => {
  console.error(error.message);
  try { console.error((ui().match(/text="[^"]+"/g)||[]).slice(0,30).join("\n")); } catch {}
  process.exitCode = 1;
}).finally(() => {
  if (changedNetwork) try {run("shell", "cmd", "connectivity", "airplane-mode", "disable"); run("shell", "svc", "wifi", "enable");} catch {}
  if (changedSensor) try {run("emu", "sensor", "set", "proximity", "1");} catch {}
  if (installed) {
    try {run("uninstall", pkg);} catch {}
    try {run("shell", "am", "start", "-n", "ro.pdm.filmeseriale/.MainActivity");} catch {}
  }
  child.kill();
});


