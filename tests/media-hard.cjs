// Hard-media regression: large-video Range streaming, corrupt/giant
// image upload, image error telemetry (never a dead overlay screen),
// playlist/manual item whose file vanished, PT/EN plain-language codes.
// Self-contained: fixtures generated in /tmp, own server instance.
// Needs a built binary (cargo build) or MEETINGPANEL_BIN.
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const net = require("node:net");
const os = require("node:os");
const path = require("node:path");

const repo = path.resolve(__dirname, "..");
const bin = process.env.MEETINGPANEL_BIN
  || path.join(repo, "target", "debug", process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
assert.ok(fs.existsSync(bin), `binary missing: ${bin} (run cargo build first)`);

const root = fs.mkdtempSync(path.join(os.tmpdir(), "panel-media-hard-"));
const port = 36721; // pool fixo aprovado (AGENTS.md), nao usar aleatoria
const base = `http://127.0.0.1:${port}`;

// 48 MiB patterned "video" (ftyp head) — Range must serve slices, not RAM.
const mediaDir = path.join(root, "cache", "shared", "media");
fs.mkdirSync(mediaDir, { recursive: true });
const big = Buffer.alloc(48 * 1024 * 1024);
for (let i = 0; i < big.length; i += 4096) big.fill(i / 4096 % 251, i, i + 4096);
Buffer.from("\0\0\0\x18ftypmp42", "latin1").copy(big);
fs.writeFileSync(path.join(mediaDir, "big.mp4"), big);
// Corrupt image: valid PNG signature, garbage body (decoder will fail).
const manualDir = path.join(root, "cache", "external", "manual");
fs.mkdirSync(manualDir, { recursive: true });
fs.writeFileSync(path.join(manualDir, "corrupt.png"),
  Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(2048, 7)]));

const server = spawn(bin, [], {
  env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
         MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_LAN: "0" },
  stdio: "ignore",
});

async function waitReady() {
  for (let i = 0; i < 100; i += 1) {
    try { if ((await fetch(`${base}/api/health`)).ok) return; } catch { /* boot */ }
    await new Promise((r) => setTimeout(r, 200));
  }
  throw new Error("server did not start");
}
const post = async (route, body) => {
  const res = await fetch(base + route, { method: "POST",
    headers: { "Content-Type": "application/json", Origin: base }, body: JSON.stringify(body) });
  return { status: res.status, json: await res.json() };
};

(async () => {
  try {
    await waitReady();
    const url = `${base}/cache/shared/media/big.mp4`;
    // Range: middle, suffix, open-ended, unsatisfiable, HEAD.
    let res = await fetch(url, { headers: { Range: "bytes=1000000-1000999" } });
    assert.equal(res.status, 206);
    assert.equal(res.headers.get("content-range"), `bytes 1000000-1000999/${big.length}`);
    assert.ok(Buffer.from(await res.arrayBuffer()).equals(big.subarray(1000000, 1001000)));
    res = await fetch(url, { headers: { Range: "bytes=-500" } });
    assert.equal(res.status, 206);
    assert.ok(Buffer.from(await res.arrayBuffer()).equals(big.subarray(big.length - 500)));
    res = await fetch(url, { headers: { Range: `bytes=${big.length - 10}-` } });
    assert.equal(res.status, 206);
    assert.equal((await res.arrayBuffer()).byteLength, 10);
    res = await fetch(url, { headers: { Range: `bytes=${big.length + 1}-` } });
    assert.equal(res.status, 416, "range past EOF");
    res = await fetch(url, { method: "HEAD" });
    assert.equal(res.status, 200);
    assert.equal(Number(res.headers.get("content-length")), big.length);

    // Uploads: corrupt, empty, unsupported, giant declared image.
    const upload = async (name, body) => {
      const r = await fetch(`${base}/api/media/upload`, { method: "POST",
        headers: { "X-Filename": encodeURIComponent(name), Origin: base }, body });
      return { status: r.status, json: await r.json() };
    };
    let up = await upload("x.png", Buffer.from("not an image at all......"));
    assert.equal(up.status, 400); assert.equal(up.json.errorCode, "mediaCorrupt");
    up = await upload("x.mp4", Buffer.alloc(0));
    assert.equal(up.status, 400); assert.equal(up.json.errorCode, "mediaCorrupt");
    assert.match(up.json.error, /vazio/);
    up = await upload("x.exe", Buffer.alloc(64, 1));
    assert.equal(up.status, 400); assert.equal(up.json.errorCode, "mediaTypeUnsupported");
    // Giant image: declared 200 MB must fail fast with a plain code,
    // without the client sending the body.
    const giant = await new Promise((resolve, reject) => {
      const socket = net.connect(port, "127.0.0.1", () => {
        socket.write("POST /api/media/upload HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\n" +
          "X-Filename: giant.png\r\nOrigin: " + base + "\r\nContent-Length: 209715200\r\nConnection: close\r\n\r\n");
      });
      let data = "";
      socket.on("data", (chunk) => { data += chunk; });
      socket.on("end", () => resolve(data));
      socket.on("error", reject);
      setTimeout(() => { socket.destroy(); resolve(data); }, 5000);
    });
    assert.match(giant, /400/);
    assert.match(giant, /mediaTooLarge/);

    // Corrupt image on air -> overlay error telemetry -> panel-visible
    // plain-language error (not "image on air" over a blank scene).
    let played = await post("/api/video", { action: "play", type: "image",
      url: "/cache/external/manual/corrupt.png", title: "Corrompida" });
    const video = played.json.overlay.video;
    assert.equal(video.mediaType, "image");
    let reported = await post("/api/video", { action: "error",
      sessionId: video.sessionId, commandRevision: video.commandRevision });
    assert.equal(reported.json.overlay.video.status, "error");
    assert.equal(reported.json.overlay.video.errorCode, "imageDisplayFailed");
    assert.match(reported.json.overlay.video.error, /Não foi possível exibir/);
    // Repeat error reports (SSE re-render re-firing the image error)
    // are idempotent: no revision bump, no persist loop.
    const settledRevision = reported.json.revision;
    for (let i = 0; i < 3; i += 1) {
      reported = await post("/api/video", { action: "error",
        sessionId: video.sessionId, commandRevision: video.commandRevision });
      assert.equal(reported.json.revision, settledRevision,
        "repeated image error must not bump revision");
      assert.equal(reported.json.overlay.video.status, "error");
    }
    // Stale session cannot poison a new playback.
    played = await post("/api/video", { action: "play", type: "image",
      url: "/cache/external/manual/corrupt.png", title: "De novo" });
    reported = await post("/api/video", { action: "error",
      sessionId: video.sessionId, commandRevision: video.commandRevision });
    assert.notEqual(reported.json.overlay.video.status, "error");
    await post("/api/video", { action: "stop" });

    // Item whose file vanished: reconcile drops it and reports the id.
    fs.writeFileSync(path.join(manualDir, "gone.mp4"), big.subarray(0, 1024));
    let saved = await post("/api/media", { action: "save", id: "hard-gone",
      type: "video", source: "playlist", title: "Sumiu",
      url: "/cache/external/manual/gone.mp4" });
    assert.equal(saved.json.ok, true, JSON.stringify(saved.json));
    fs.unlinkSync(path.join(manualDir, "gone.mp4"));
    const reconciled = await post("/api/media", { action: "reconcile" });
    assert.ok(reconciled.json.removedIds.includes("hard-gone"),
      JSON.stringify(reconciled.json.removedIds));

    // Frontend guards: overlay reports image errors, unknown duration
    // renders --:--, both catalogs carry the plain-language codes.
    const overlay = fs.readFileSync(path.join(repo, "src/web/overlay.js"), "utf8");
    assert.match(overlay, /mediaImage\.addEventListener\("error"[\s\S]*?action:"error"/);
    // Overlay half of the loop guard: failed session never re-sets src.
    assert.match(overlay, /function mediaFailed\(video\)/);
    assert.match(overlay, /const failed = mediaFailed\(video\);[\s\S]*?if \(failed\) \{[\s\S]*?removeAttribute\("src"\)/);
    const panel = fs.readFileSync(path.join(repo, "src/web/panel.js"), "utf8");
    assert.match(panel, /--:--/);
    assert.match(panel, /videoState\.errorCode/);
    for (const file of ["pt-BR.json", "en-US.json"]) {
      const keys = JSON.parse(fs.readFileSync(
        path.join(repo, "src/web/i18n", file), "utf8")).keys;
      for (const key of ["mediaTooLarge", "mediaCorrupt", "mediaLinkInvalid",
        "mediaDownloadFailed", "mediaTypeUnsupported", "mediaPlaybackFailed",
        "imageDisplayFailed"]) assert.ok(keys[key], `${file} missing ${key}`);
    }
    console.log("media-hard: all checks passed");
  } finally {
    server.kill();
    fs.rmSync(root, { recursive: true, force: true });
  }
})().catch((error) => { console.error(error); process.exit(1); });
