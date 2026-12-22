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
(async () => {
  await new Promise((resolve,reject) => {
    child.stdout.once("data", resolve);
    child.once("error", reject);
    child.once("exit", code => reject(new Error("Server exited: " + code)));
  });
  const signUp = await call("/api/auth/signup", "POST", user);
  const authorization = signUp.ok ? signUp : await call("/api/auth/login", "POST", user);
  assert.ok(authorization.ok);
  const {token} = await authorization.json();
  run("install", "-r", require("node:path").join(__dirname, "app/build/outputs/apk/debug/app-debug.apk"));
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
  await waitFor(ui, x => x.includes("Interstellar") && x.includes("Sincronizare terminat"), "Room populated and sync date");
  console.log("Login, Room list and DataStore timestamp visible");
  changedNetwork = true;
  run("shell", "cmd", "connectivity", "airplane-mode", "enable");
  await waitFor(ui, x => x.includes("Offline"), "offline indicator");
  run("shell", "am", "force-stop", pkg);
  run("shell", "am", "start", "-W", "-n", activity);
  await waitFor(ui, x => x.includes("Offline") && x.includes("Interstellar") && x.includes(user.username),
    "Room list and session after offline restart");
  console.log("Room and DataStore verified after offline restart");
  await waitFor(ui, x => x.includes("Sincronizare în așteptare"), "automatic work queued after offline launch");
  tapText("Anulează sincronizarea");
  await waitFor(ui, x => x.includes("Sincronizare anulată"), "user cancelled the queued work");
  console.log("Automatic WorkManager request and cancellation verified");
  tapText("Sincronizează din nou");
  await waitFor(ui, x => x.includes("Sincronizare în așteptare"), "queued work");
  const update = await call("/api/films", "POST", {
    title: "Test fundal Android2", kind: "serial", rating: 5, releaseDate: "2020-02-29", watched: false
  }, token);
  assert.ok(update.ok);
  run("shell", "input", "keyevent", "3");
  run("shell", "cmd", "connectivity", "airplane-mode", "disable");
  changedNetwork = false;
  await waitFor(() => run("shell", "dumpsys", "notification"), x =>
    x.split("\n").some(line => line.includes("NotificationRecord") && line.includes(pkg) && line.includes("film_sync")),
    "WorkManager notification", 65000);
  run("shell", "am", "start", "-W", "-n", activity);
  await waitFor(() => { const screen = ui(); if (!screen.includes("Test fundal Android2")) run("shell", "input", "swipe", "320", "410", "320", "920", "350"); return screen; }, x => x.includes("Test fundal Android2") || x.includes("6 titluri"), "updated Room list");
  console.log("Queued WorkManager job completed in background, posted notification and updated list");
})().catch(error => {console.error(error.message); process.exitCode = 1;})
  .finally(() => {
    if (changedNetwork) try {run("shell", "cmd", "connectivity", "airplane-mode", "disable");} catch {}
    if (installed) {
      try {run("uninstall", pkg);} catch {}
      try {run("shell", "am", "start", "-n", "ro.pdm.filmeseriale/.MainActivity");} catch {}
    }
    child.kill();
  });



