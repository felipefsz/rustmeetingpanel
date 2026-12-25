// Falha induzida, reproduzível e hermético (docs/FAULT-INJECTION.md):
// nenhum caso toca a rede real — todo o tráfego de saída do servidor
// passa por um proxy local que responde 500 a qualquer CONNECT.
//   node tests/fault-injection.cjs [--bin=target/release/meetingpanel]
// Casos e resultado esperado:
//  1. kill -9 no meio do timer (estado já persistido) -> reinicia com o
//     timer rodando, mesma âncora startedAt, elapsed contando também o
//     tempo morto (âncora de parede sobrevive ao restart).
//  2. kill -9 logo após a mutação (dentro do debounce de 250 ms) ->
//     state.json nunca rasgado (rename atômico); a mutação pode se
//     perder (<1 s, contrato do writer), o servidor sempre sobe.
//  3. upstream 500 (proxy) no refresh forçado -> semana com seed local
//     ativa offline ("Usando a cópia local"); semana sem cópia ->
//     startup=error + onlineStatus=offline, reunião anterior intacta,
//     painel/overlay seguem respondendo.
//  4. escrita do estado falhando (state.json vira diretório) -> API
//     viva, estado em memória avança, falha logada, e ao liberar o
//     caminho o retry (5 s) grava a revisão pendente sem nova mutação.
//  5. disco cheio de verdade (tmpfs pequeno, só Linux com permissão de
//     mount; SKIP honesto onde não dá) -> mesmo esperado do caso 4.
// Salto de relógio do PC não dá para induzir sem mexer no relógio do
// sistema: coberto por unit test (clock.rs::steady_clock_*).
const { spawn, execFileSync } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const net = require("node:net");

const args = process.argv.slice(2);
const binArg = args.find((a) => a.startsWith("--bin="))?.split("=")[1];
const bin = binArg || process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target",
  "debug", process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
if (!fs.existsSync(bin)) {
  console.error(`FAIL binário não encontrado: ${bin} (rode cargo build antes)`);
  process.exit(2);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let failures = 0;
function check(name, ok, detail = "") {
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${detail ? ` — ${detail}` : ""}`);
  if (!ok) failures++;
}

// Proxy que responde 500 a tudo: upstream (WOL/CDN/hub) sempre quebrado.
const connects = [];
const proxy = net.createServer((socket) => {
  socket.once("data", (data) => {
    connects.push(data.toString().split("\r\n")[0]);
    socket.end("HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
  });
  socket.on("error", () => {});
});

const portPool = [33099, 34827, 38833, 46839]; let poolIdx = 0; // pool fixo aprovado (AGENTS.md)
const children = new Set();
function startServer(root, proxyPort) {
  const port = portPool[poolIdx++ % portPool.length];
  const child = spawn(bin, [], {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0",
      HTTPS_PROXY: `http://127.0.0.1:${proxyPort}`, HTTP_PROXY: `http://127.0.0.1:${proxyPort}`,
      NO_PROXY: "127.0.0.1,localhost" },
    stdio: ["ignore", "pipe", "pipe"],
  });
  // stdout capturado: no disco cheio o log em arquivo também não grava,
  // mas a linha "falha ao gravar" sai no stdout (log_line imprime).
  let output = "";
  child.stdout.on("data", (d) => { output = (output + d).slice(-65536); });
  child.stderr.on("data", (d) => { output = (output + d).slice(-65536); });
  child.output = () => output;
  children.add(child);
  child.on("exit", () => children.delete(child));
  return { child, base: `http://127.0.0.1:${port}` };
}
async function waitHealth(base, timeoutMs = 15000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try { if ((await fetch(`${base}/api/health`)).ok) return true; } catch {}
    await sleep(150);
  }
  return false;
}
async function call(base, method, route, body) {
  const response = await fetch(base + route, {
    method,
    headers: body ? { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" } : undefined,
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(10000),
  });
  const text = await response.text();
  let json = null;
  try { json = JSON.parse(text); } catch {}
  return { status: response.status, json, text };
}
const getState = async (base) => (await call(base, "GET", "/api/state")).json;
async function waitFor(label, fn, timeoutMs = 15000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = await fn();
    if (value) return value;
    await sleep(200);
  }
  console.log(`  (timeout esperando: ${label})`);
  return null;
}
function makeRoot() {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-fault-"));
  fs.mkdirSync(path.join(root, "storage"), { recursive: true });
  fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
  return root;
}
const diskState = (root) => JSON.parse(fs.readFileSync(path.join(root, "storage/state.json"), "utf8"));
async function killHard(child) {
  child.kill("SIGKILL");
  await new Promise((r) => child.once("exit", r));
}

async function caseKillMidTimer(proxyPort) {
  const root = makeRoot();
  let srv = startServer(root, proxyPort);
  check("kill-timer: sobe", await waitHealth(srv.base));
  await call(srv.base, "POST", "/api/timer", { action: "setDuration", value: 300 });
  await call(srv.base, "POST", "/api/timer", { action: "start" });
  // Espera a âncora chegar ao disco (debounce 250 ms) e o timer andar.
  const persisted = await waitFor("timer no disco", () => {
    try { const s = diskState(root); return s.timer?.status === "running" && s; } catch { return null; }
  });
  check("kill-timer: timer persistido antes do kill", !!persisted);
  await sleep(1200);
  const before = await getState(srv.base);
  const killedAt = Date.now();
  await killHard(srv.child);
  await sleep(1500); // tempo morto também conta (âncora de parede)
  srv = startServer(root, proxyPort);
  check("kill-timer: reinicia", await waitHealth(srv.base));
  const after = await getState(srv.base);
  check("kill-timer: timer segue rodando", after.timer?.status === "running", `status=${after.timer?.status}`);
  check("kill-timer: mesma âncora startedAt", after.timer?.startedAt === before.timer?.startedAt,
    `${before.timer?.startedAt} -> ${after.timer?.startedAt}`);
  const gained = (after.timer?.elapsedMillis ?? 0) - (before.timer?.elapsedMillis ?? 0);
  const wall = Date.now() - killedAt;
  check("kill-timer: elapsed cobre o tempo morto", gained >= wall - 2000 && gained <= wall + 3000,
    `elapsed +${gained} ms, parede ${wall} ms`);
  check("kill-timer: duração preservada", after.timer?.durationSeconds === 300);
  await killHard(srv.child);
  fs.rmSync(root, { recursive: true, force: true });
}

async function caseKillInsideDebounce(proxyPort) {
  const root = makeRoot();
  let srv = startServer(root, proxyPort);
  check("kill-debounce: sobe", await waitHealth(srv.base));
  for (let round = 0; round < 3; round++) {
    const value = 600 + round;
    await call(srv.base, "POST", "/api/timer", { action: "setDuration", value });
    await killHard(srv.child); // dentro da janela de coalescência
    let parsed = null;
    try { parsed = diskState(root); } catch {}
    check(`kill-debounce[${round}]: state.json íntegro`, !!parsed,
      parsed ? `durationSeconds=${parsed.timer?.durationSeconds} (novo=${value}, perder é o contrato)` : "JSON rasgado");
    srv = startServer(root, proxyPort);
    check(`kill-debounce[${round}]: reinicia`, await waitHealth(srv.base));
  }
  await killHard(srv.child);
  fs.rmSync(root, { recursive: true, force: true });
}

async function caseUpstream500(proxyPort) {
  const root = makeRoot();
  const srv = startServer(root, proxyPort);
  check("upstream-500: sobe mesmo com upstream quebrado", await waitHealth(srv.base));
  // Seed embutido é pt/meio de semana 2026-W36; fixa o modo para o
  // resultado não depender do dia da semana em que o teste roda.
  await call(srv.base, "POST", "/api/settings", { settings: { sourceLanguage: "pt" } });
  // meetingMode só muda pelo endpoint dedicado (settings o ignora);
  // ele dispara um refresh da semana atual que o próximo supersede.
  await call(srv.base, "POST", "/api/meeting-type", { mode: "midweek" });
  const connectsBefore = connects.length;
  const refresh36 = await call(srv.base, "POST", "/api/refresh", { year: 2026, week: 36, force: true });
  const rev36 = refresh36.json?.state?.revision ?? 0;
  const seeded = await waitFor("refresh offline com seed", async () => {
    const s = await getState(srv.base);
    return s.revision > rev36 && s.startup?.status !== "preparing" && s;
  });
  check("upstream-500: proxy viu o WOL", connects.slice(connectsBefore).some((c) => c.includes("wol.jw.org")),
    connects.slice(connectsBefore).join("; ") || "nenhum CONNECT");
  check("upstream-500: seed local ativa offline",
    seeded?.startup?.status === "ready" && seeded?.meeting?.year === 2026 && seeded?.meeting?.week === 36,
    `startup=${seeded?.startup?.status} meeting=${seeded?.meeting?.year}-W${seeded?.meeting?.week}`);
  check("upstream-500: aviso de cópia local", /cópia local/.test(seeded?.startup?.message || ""),
    seeded?.startup?.message);
  // Semana sem seed nem cache: erro honesto, sem apagar a reunião atual.
  const refresh37 = await call(srv.base, "POST", "/api/refresh", { year: 2026, week: 37, force: true });
  const rev37 = refresh37.json?.state?.revision ?? 0;
  const failed = await waitFor("refresh sem cópia", async () => {
    const s = await getState(srv.base);
    return s.revision > rev37 && s.startup?.status === "error" && s;
  });
  check("upstream-500: sem cópia -> startup=error + offline",
    !!failed && failed.activity?.onlineStatus === "offline" && !!failed.lastError,
    `online=${failed?.activity?.onlineStatus} lastError=${failed?.lastError}`);
  check("upstream-500: reunião anterior intacta", failed?.meeting?.week === 36);
  const action = await call(srv.base, "POST", "/api/action", { action: "cover" });
  check("upstream-500: painel/overlay seguem operando", action.status === 200, `action=${action.status}`);
  await killHard(srv.child);
  fs.rmSync(root, { recursive: true, force: true });
}

async function writeFailureScenario(label, root, proxyPort, breakDisk, fixDisk, diskStaysReadable = false) {
  const srv = startServer(root, proxyPort);
  check(`${label}: sobe`, await waitHealth(srv.base));
  await call(srv.base, "POST", "/api/notification", { message: `${label} antes` });
  const persisted = await waitFor("persistência inicial", () => {
    try { return diskState(root).revision >= 1 && diskState(root); } catch { return null; }
  });
  check(`${label}: estado inicial no disco`, !!persisted, `revision=${persisted?.revision}`);
  await breakDisk();
  const mutation = await call(srv.base, "POST", "/api/notification", { message: `${label} durante` });
  check(`${label}: mutação aceita com disco quebrado`, mutation.status === 200, `status=${mutation.status}`);
  const logPath = path.join(root, "storage/meetingpanel.log");
  const logged = await waitFor("falha logada", () =>
    srv.child.output().includes("falha ao gravar o estado") ||
    (fs.existsSync(logPath) && fs.readFileSync(logPath, "utf8").includes("falha ao gravar o estado")), 20000);
  check(`${label}: falha de escrita logada`, !!logged);
  const during = await getState(srv.base);
  let diskDuring = null;
  try { diskDuring = diskState(root); } catch {}
  if (diskStaysReadable) {
    check(`${label}: state.json antigo íntegro durante a falha (nunca truncado)`,
      !!diskDuring && diskDuring.revision <= during.revision,
      diskDuring ? `disco revision=${diskDuring.revision}` : "state.json ilegível/truncado");
  }
  check(`${label}: API viva e memória à frente do disco`,
    during.revision > (persisted?.revision ?? 0), `memória revision=${during.revision}`);
  await fixDisk();
  // Sem nova mutação: o retry do writer (5 s) grava a revisão pendente.
  const recovered = await waitFor("retry grava pendente", () => {
    try { const s = diskState(root); return s.revision >= during.revision && s; } catch { return null; }
  }, 20000);
  check(`${label}: retry persiste sem nova mutação`, !!recovered,
    `disco revision=${recovered?.revision} memória=${during.revision}`);
  await killHard(srv.child);
}

async function caseWriteFailure(proxyPort) {
  const root = makeRoot();
  const statePath = path.join(root, "storage/state.json");
  await writeFailureScenario("escrita-falha", root, proxyPort,
    async () => { fs.rmSync(statePath); fs.mkdirSync(statePath); },
    async () => { fs.rmdirSync(statePath); });
  fs.rmSync(root, { recursive: true, force: true });
}

async function caseDiskFull(proxyPort) {
  if (process.platform !== "linux") {
    console.log("SKIP disco-cheio: tmpfs é Linux (o caso escrita-falha cobre o mesmo caminho de erro)");
    return;
  }
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-full-"));
  try {
    execFileSync("mount", ["-t", "tmpfs", "-o", "size=512k", "tmpfs", root], { stdio: "pipe" });
  } catch {
    console.log("SKIP disco-cheio: sem permissão de mount neste ambiente (o caso escrita-falha cobre o mesmo caminho de erro)");
    fs.rmSync(root, { recursive: true, force: true });
    return;
  }
  try {
    fs.mkdirSync(path.join(root, "storage"), { recursive: true });
    fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
    const filler = path.join(root, "filler.bin");
    await writeFailureScenario("disco-cheio", root, proxyPort,
      async () => {
        await sleep(1000); // backup automático do boot assenta antes de encher
        const stat = fs.statfsSync(root);
        const avail = stat.bavail * stat.bsize;
        const leave = 8192;
        if (avail > leave) fs.writeFileSync(filler, Buffer.alloc(avail - leave));
        console.log(`  (tmpfs 512k cheio: restam ~${leave} B livres)`);
      },
      async () => { fs.rmSync(filler, { force: true }); }, true);
  } finally {
    try { execFileSync("umount", [root], { stdio: "pipe" }); } catch {}
    fs.rmSync(root, { recursive: true, force: true });
  }
}

(async () => {
  await new Promise((r) => proxy.listen(45721, "127.0.0.1", r));
  const proxyPort = proxy.address().port;
  console.log(`fault-injection bin=${bin}`);
  try {
    await caseKillMidTimer(proxyPort);
    await caseKillInsideDebounce(proxyPort);
    await caseUpstream500(proxyPort);
    await caseWriteFailure(proxyPort);
    await caseDiskFull(proxyPort);
  } finally {
    for (const child of children) child.kill("SIGKILL");
    proxy.close();
  }
  console.log(failures ? `FAIL fault-injection: ${failures} caso(s)` : "PASS fault-injection");
  process.exit(failures ? 1 : 0);
})().catch((error) => {
  console.error(error);
  for (const child of children) child.kill("SIGKILL");
  process.exit(1);
});
