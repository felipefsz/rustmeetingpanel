"use strict";

// cfg audit guard: the Windows CI job broke twice on cfg mistakes that a
// Linux-only `cargo clippy` cannot see (a Linux helper left ungated ->
// dead_code on Windows; a test feeding "/xdg" to is_absolute() code ->
// not absolute on Windows), and cross-checking Windows locally needs
// MSVC/lib.exe for the C dependencies. This static check evaluates every
// #[cfg(...)] in src/*.rs + build.rs against 8 environments
// (windows/linux/macos/other x test/non-test) and flags:
//
//   1. dangling reference: an item referenced from code compiled in an
//      environment where the item itself does not exist;
//   2. dead on a target: an item that exists in an environment but is
//      never referenced from code compiled there (dead_code under
//      clippy -D warnings; this is a binary crate, so `pub` in a private
//      module does not exempt it -- use #[allow(dead_code)] if intended);
//   3. rooted path literal of one OS fed to a function that branches on
//      is_absolute(), from code compiled on the other OS (the "/xdg"
//      test bug; make the literal host-adaptive with cfg!(windows));
//   4. std::os::unix / std::os::windows and the cfg(windows) crates from
//      Cargo.toml referenced outside a matching cfg environment.
//
// cfg!(...) is a runtime guard: code under it is still compiled on every
// OS, so it does not narrow an environment here (that is the point).
// Known limits: name-based usage search (same-file word occurrences,
// qualified `module::name` / use-imports across files), no enum-variant
// or struct-field dead-code check, unsupported cfg shapes fail loudly
// instead of being silently skipped. `--self-test` proves the checker
// rejects the two historical patterns on synthetic sources.

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");

// ------------------------------------------------------------- cfg eval

const OSES = ["windows", "linux", "macos", "other"];
const ENVS = [];
for (const os of OSES) for (const test of [false, true]) ENVS.push({ os, test });
const envName = (e) => `${e.os}${e.test ? "+test" : ""}`;

// Parse a cfg expression into an AST; unknown atoms are an error so a
// new cfg shape cannot slip past the audit unnoticed.
function parseCfg(src, where) {
  let i = 0;
  const fail = (msg) => { throw new Error(`${where}: cfg ${msg}: ${src}`); };
  function skipWs() { while (i < src.length && /\s/.test(src[i])) i++; }
  function parseExpr() {
    skipWs();
    const m = /^[A-Za-z_][A-Za-z0-9_]*/.exec(src.slice(i));
    if (!m) fail("expected identifier");
    const name = m[0];
    i += name.length;
    skipWs();
    if (src[i] === "(") {
      if (!["any", "all", "not"].includes(name)) fail(`unsupported combinator ${name}`);
      i++;
      const args = [];
      for (;;) {
        args.push(parseExpr());
        skipWs();
        if (src[i] === ",") { i++; continue; }
        if (src[i] === ")") { i++; break; }
        fail("expected , or )");
      }
      if (name === "not" && args.length !== 1) fail("not() takes one argument");
      return { op: name, args };
    }
    if (src[i] === "=") {
      i++;
      skipWs();
      const s = /^"([^"]*)"/.exec(src.slice(i));
      if (!s) fail("expected string value");
      i += s[0].length;
      if (!["target_os", "target_family", "target_arch", "target_env", "feature"].includes(name)) {
        fail(`unsupported key ${name}`);
      }
      return { op: "eq", key: name, value: s[1] };
    }
    return { op: "flag", name };
  }
  const ast = parseExpr();
  skipWs();
  if (i !== src.length) fail("trailing characters");
  return ast;
}

function evalCfg(ast, env, where) {
  switch (ast.op) {
    case "any": return ast.args.some((a) => evalCfg(a, env, where));
    case "all": return ast.args.every((a) => evalCfg(a, env, where));
    case "not": return !evalCfg(ast.args[0], env, where);
    case "eq": {
      if (ast.key === "target_os") return env.os === ast.value;
      if (ast.key === "target_family") {
        return ast.value === "unix" ? env.os === "linux" || env.os === "macos"
          : ast.value === "windows" ? env.os === "windows" : false;
      }
      // target_arch/target_env: both shipped targets are x86_64; treat
      // gnu/msvc by OS so a future cfg still evaluates sanely.
      if (ast.key === "target_arch") return ast.value === "x86_64";
      if (ast.key === "target_env") return env.os === "windows" ? ast.value === "msvc" : ast.value === "gnu";
      // This audit models the default build: optional features are off
      // and their module files are excluded below (clippy --features
      // native covers them).
      if (ast.key === "feature") return false;
      throw new Error(`${where}: unhandled cfg key ${ast.key}`);
    }
    case "flag": {
      if (ast.name === "windows") return env.os === "windows";
      if (ast.name === "unix") return env.os === "linux" || env.os === "macos";
      if (ast.name === "test") return env.test;
      if (ast.name === "debug_assertions") return true; // conservative: exists
      throw new Error(`${where}: unsupported cfg flag ${ast.name} (extend cfg-static.cjs)`);
    }
  }
  throw new Error(`${where}: bad cfg AST`);
}

// Environment set (indices into ENVS) where a list of cfg ASTs all hold.
function envSet(asts, where) {
  const set = new Set();
  ENVS.forEach((env, idx) => {
    if (asts.every((a) => evalCfg(a, env, where))) set.add(idx);
  });
  return set;
}
const ALL_ENVS = new Set(ENVS.map((_, i) => i));
const intersect = (a, b) => new Set([...a].filter((x) => b.has(x)));
const isSubset = (a, b) => [...a].every((x) => b.has(x));
const envList = (set) => [...set].map((i) => envName(ENVS[i])).join(", ");

// ------------------------------------------------------- source blanking

// Blank comments and string/char literals (same length, newlines kept)
// so brace matching and name search see only code. Format-string
// captures {name} are kept: they are real usages of consts/locals.
function blankSource(src) {
  const out = src.split("");
  const blank = (from, to) => {
    for (let k = from; k < to && k < src.length; k++) {
      if (out[k] !== "\n") out[k] = " ";
    }
  };
  let i = 0;
  while (i < src.length) {
    if (/^#\[cfg(_attr)?\(/.test(src.slice(i, i + 12))) {
      // Keep cfg attributes verbatim: target_os = "linux" is data the
      // audit evaluates, not a string literal to blank.
      let depth = 0, j = i + 1;
      for (; j < src.length; j++) {
        if (src[j] === "[") depth++;
        else if (src[j] === "]" && --depth === 0) { j++; break; }
      }
      i = j;
      continue;
    }
    const two = src.slice(i, i + 2);
    if (two === "//") {
      let j = src.indexOf("\n", i);
      if (j < 0) j = src.length;
      blank(i, j); i = j;
    } else if (two === "/*") {
      let depth = 1, j = i + 2;
      while (j < src.length && depth > 0) {
        if (src.startsWith("/*", j)) { depth++; j += 2; }
        else if (src.startsWith("*/", j)) { depth--; j += 2; }
        else j++;
      }
      blank(i, j); i = j;
    } else if (src[i] === '"' || ((src[i] === "b" || src[i] === "r") && /^(b|br|r)(#*)"/.test(src.slice(i, i + 8)))) {
      // String, byte string, or raw string r#"..."#.
      const m = /^(b|br|r)?(#*)"/.exec(src.slice(i));
      const hashes = m[2] || "";
      const isRaw = (m[1] || "").includes("r");
      let j = i + m[0].length;
      if (isRaw) {
        const close = '"' + hashes;
        const end = src.indexOf(close, j);
        j = end < 0 ? src.length : end + close.length;
      } else {
        while (j < src.length) {
          if (src[j] === "\\") { j += 2; continue; }
          if (src[j] === '"') { j++; break; }
          j++;
        }
      }
      // Preserve {capture} segments inside the literal.
      const literal = src.slice(i, j);
      blank(i, j);
      for (const cap of literal.matchAll(/\{([A-Za-z_][A-Za-z0-9_]*)(?::[^}]*)?\}/g)) {
        for (let k = 0; k < cap[0].length; k++) out[i + cap.index + k] = cap[0][k];
      }
      i = j;
    } else if (src[i] === "'") {
      // Char literal ('x', '\n', '\u{..}') vs lifetime ('a, '_).
      const m = /^'(\\(u\{[0-9a-fA-F]+\}|x[0-9a-fA-F]{2}|.)|[^'\\])'/.exec(src.slice(i));
      if (m) { blank(i, i + m[0].length); i += m[0].length; }
      else i++;
    } else {
      i++;
    }
  }
  return out.join("");
}

function lineOf(src, pos) {
  let line = 1;
  for (let k = 0; k < pos && k < src.length; k++) if (src[k] === "\n") line++;
  return line;
}

// Matching close brace for the "{" at pos in blanked code.
function matchBrace(code, pos) {
  let depth = 0;
  for (let i = pos; i < code.length; i++) {
    if (code[i] === "{") depth++;
    else if (code[i] === "}" && --depth === 0) return i;
  }
  return code.length - 1;
}

// End of an item starting at `start`: body brace block, or ";" for
// declarations / const / static / type / mod.
function itemEnd(code, start, kind) {
  let paren = 0, bracket = 0, brace = 0;
  for (let i = start; i < code.length; i++) {
    const c = code[i];
    if (c === "(") paren++;
    else if (c === ")") paren--;
    else if (c === "[") bracket++;
    else if (c === "]") bracket--;
    else if (paren === 0 && bracket === 0) {
      if (c === "{") {
        if (["fn", "struct", "enum", "trait", "mod", "impl"].includes(kind) && brace === 0) {
          return matchBrace(code, i) + 1;
        }
        brace++;
      } else if (c === "}") {
        if (brace === 0) return i; // enclosing block closed: malformed item
        brace--;
      } else if (c === ";" && brace === 0) {
        return i + 1;
      }
    }
  }
  return code.length;
}

// Attributes immediately preceding `pos` (blanked code: doc comments are
// already spaces). Returns [{text, start}] in source order.
function precedingAttrs(code, pos) {
  const attrs = [];
  let end = pos;
  for (;;) {
    let j = end - 1;
    while (j >= 0 && /\s/.test(code[j])) j--;
    if (j < 0 || code[j] !== "]") break;
    // Find the matching "#[" backwards.
    let depth = 0, start = -1;
    for (let k = j; k >= 0; k--) {
      if (code[k] === "]") depth++;
      else if (code[k] === "[") {
        depth--;
        if (depth === 0) { start = k; break; }
      }
    }
    if (start < 1 || code[start - 1] !== "#") break;
    attrs.unshift({ text: code.slice(start + 1, j), start: start - 1 });
    end = start - 1;
  }
  return attrs;
}

// ------------------------------------------------------------ file model

function parseFile(file) {
  const { path: filePath, src } = file;
  const code = blankSource(src);
  const where = filePath;
  const items = []; // {name, kind, start, end, cfgAsts, attrs, method}
  const implSpans = []; // {start, end, trait}
  const modSpans = []; // {start, end, cfgAsts, name}

  const depths = new Int32Array(code.length + 1);
  for (let i = 0; i < code.length; i++) {
    depths[i + 1] = depths[i] + (code[i] === "{" ? 1 : code[i] === "}" ? -1 : 0);
  }
  const depthAt = (pos) => depths[pos];

  // impl blocks first (methods live at depth 1 inside them).
  for (const m of code.matchAll(/(?:^|\n)[ \t]*(impl)\b([^{;]*)\{/g)) {
    const start = m.index + m[0].indexOf("impl");
    if (depthAt(start) !== 0) continue;
    const brace = m.index + m[0].length - 1;
    implSpans.push({
      start, end: matchBrace(code, brace) + 1,
      trait: /\bfor\b/.test(m[2]),
      cfgAsts: cfgAstsOf(precedingAttrs(code, start), where),
    });
  }

  const itemRe = /(?:^|\n)([ \t]*)(pub(?:\([^)]*\))?[ \t]+)?(async[ \t]+)?(unsafe[ \t]+)?(fn|struct|enum|const|static|type|trait|mod)[ \t]+([A-Za-z_][A-Za-z0-9_]*)/g;
  for (const m of code.matchAll(itemRe)) {
    const kind = m[5];
    const name = m[6];
    const start = m.index + (m[0].startsWith("\n") ? 1 : 0) + m[1].length;
    const depth = depthAt(start);
    const attrs = precedingAttrs(code, start);
    const cfgAsts = cfgAstsOf(attrs, where);
    const end = itemEnd(code, start, kind);
    if (kind === "mod" && depth === 0) {
      modSpans.push({ start, end, cfgAsts, name });
      items.push({ name, kind, start, end, cfgAsts, attrs, file: filePath, method: false });
      continue;
    }
    if (depth === 0) {
      items.push({ name, kind, start, end, cfgAsts, attrs, file: filePath, method: false });
    } else if (depth === 1) {
      const impl = implSpans.find((s) => start > s.start && start < s.end);
      const mod = modSpans.find((s) => start > s.start && start < s.end);
      if (impl && !impl.trait && kind === "fn") {
        items.push({
          name, kind, start, end, attrs, file: filePath, method: true,
          cfgAsts: [...impl.cfgAsts, ...cfgAsts],
        });
      }
      // Items inside an inline mod (the #[cfg(test)] mod tests helpers)
      // are not audited as items: they are test-local, clippy's test
      // build already dead-checks them, and their short names collide
      // with locals. The mod item itself carries the cfg environment.
      // depth-1 inside trait/enum/struct: not an audited item.
    }
    // depth >= 2: nested fn inside a fn body; inherits the outer item env.
  }

  // cfg-gated statements/blocks inside bodies (and cfg'd use at top).
  const stmtScopes = []; // {start, end, cfgAsts}
  const itemAttrStarts = new Set();
  for (const item of items) for (const a of item.attrs) itemAttrStarts.add(a.start);
  for (const s of implSpans) {
    for (const a of precedingAttrs(code, s.start)) itemAttrStarts.add(a.start);
  }
  let cfgAttrCount = 0;
  for (const m of code.matchAll(/#\[cfg\(/g)) {
    cfgAttrCount++;
    if (itemAttrStarts.has(m.index)) continue;
    // Attribute span: matching ] for the [ after #.
    let depth = 0, attrEnd = -1;
    for (let i = m.index + 1; i < code.length; i++) {
      if (code[i] === "[") depth++;
      else if (code[i] === "]" && --depth === 0) { attrEnd = i + 1; break; }
    }
    const inner = code.slice(m.index + 6, attrEnd - 2); // inside cfg(...)
    const asts = [parseCfg(inner, where)];
    // Statement span after the attribute.
    let j = attrEnd;
    while (j < code.length && /\s/.test(code[j])) j++;
    let end;
    if (code[j] === "{") {
      end = matchBrace(code, j) + 1;
    } else if (/^(if|match|while|for)\b/.test(code.slice(j))) {
      // Through the first depth-0 brace block, plus any else chain.
      let paren = 0, bracket = 0, k = j;
      for (; k < code.length; k++) {
        if (code[k] === "(") paren++;
        else if (code[k] === ")") paren--;
        else if (code[k] === "[") bracket++;
        else if (code[k] === "]") bracket--;
        else if (code[k] === "{" && paren === 0 && bracket === 0) break;
        else if (code[k] === ";" && paren === 0 && bracket === 0) break;
      }
      end = code[k] === "{" ? matchBrace(code, k) + 1 : k + 1;
      for (;;) {
        let e = end;
        while (e < code.length && /\s/.test(code[e])) e++;
        if (!/^else\b/.test(code.slice(e))) break;
        let k2 = e + 4, paren2 = 0, bracket2 = 0;
        for (; k2 < code.length; k2++) {
          if (code[k2] === "(") paren2++;
          else if (code[k2] === ")") paren2--;
          else if (code[k2] === "[") bracket2++;
          else if (code[k2] === "]") bracket2--;
          else if (code[k2] === "{" && paren2 === 0 && bracket2 === 0) break;
        }
        if (code[k2] !== "{") break;
        end = matchBrace(code, k2) + 1;
      }
    } else if (/^(let|use|return|const|static)\b/.test(code.slice(j)) || /[A-Za-z_]/.test(code[j] || "")) {
      // Expression/let/use statement: to the ";" at depth 0. A cfg on a
      // struct field / enum variant / match arm lands here too and its
      // "statement" would swallow the rest of the definition -- detect
      // that by checking the enclosing item kind below.
      let paren = 0, bracket = 0, brace = 0, k = j;
      for (; k < code.length; k++) {
        const c = code[k];
        if (c === "(") paren++;
        else if (c === ")") paren--;
        else if (c === "[") bracket++;
        else if (c === "]") bracket--;
        else if (c === "{") brace++;
        else if (c === "}") { if (brace === 0) break; brace--; }
        else if (c === ";" && paren === 0 && bracket === 0 && brace === 0) { k++; break; }
        else if (c === "," && paren === 0 && bracket === 0 && brace === 0 && depthAt(j) > 0
          && !/^(let|use|return)\b/.test(code.slice(j))) break;
      }
      end = k;
    } else {
      throw new Error(`${where}:${lineOf(src, m.index)}: unsupported cfg position`);
    }
    // A cfg inside a struct/enum/trait definition (field/variant) is not
    // modelled: fail loudly rather than audit it wrong.
    const enclosing = items
      .filter((it) => m.index > it.start && m.index < it.end)
      .sort((a, b) => b.start - a.start)[0];
    if (enclosing && ["struct", "enum", "trait"].includes(enclosing.kind)
      && !items.some((it) => it !== enclosing && m.index > it.start && m.index < it.end
        && it.kind === "fn")) {
      throw new Error(
        `${where}:${lineOf(src, m.index)}: cfg inside ${enclosing.kind} ${enclosing.name} ` +
        "is not modelled by cfg-static.cjs; extend the checker");
    }
    stmtScopes.push({ start: m.index, end, cfgAsts: asts });
  }

  return { path: filePath, src, code, items, stmtScopes, cfgAttrCount, modSpans };
}

function cfgAstsOf(attrs, where) {
  const asts = [];
  for (const attr of attrs) {
    const m = /^cfg\((.*)\)$/s.exec(attr.text.trim());
    if (m) asts.push(parseCfg(m[1], where));
  }
  return asts;
}

// Environment set a position is compiled in: enclosing item + cfg stmts.
function envAt(parsed, pos) {
  let set = new Set(ALL_ENVS);
  const enclosing = parsed.items
    .filter((it) => pos >= it.start && pos < it.end)
    .sort((a, b) => b.start - a.start)[0];
  if (enclosing) set = intersect(set, envSet(enclosing.cfgAsts, parsed.path));
  for (const scope of parsed.stmtScopes) {
    if (pos >= scope.start && pos < scope.end) {
      set = intersect(set, envSet(scope.cfgAsts, parsed.path));
    }
  }
  return set;
}

// ----------------------------------------------------------------- audit

function analyze(files, windowsCrates = []) {
  const parsedFiles = files.map(parseFile);
  const errors = [];
  const err = (file, pos, msg) => {
    const parsed = parsedFiles.find((p) => p.path === file);
    errors.push(`${file}:${lineOf(parsed.src, pos)}: ${msg}`);
  };

  // Group same-name items in one file: cfg variants of one definition
  // (e.g. restrict_permissions x3) share references.
  const groups = new Map();
  for (const parsed of parsedFiles) {
    for (const item of parsed.items) {
      const key = `${parsed.path}::${item.name}`;
      if (!groups.has(key)) groups.set(key, { parsed, name: item.name, items: [] });
      groups.get(key).items.push(item);
    }
  }

  const moduleOf = (filePath) => path.basename(filePath, ".rs");

  // Word occurrences per file, computed once (the per-group regex scan
  // over every file was the slow path).
  const wordPositions = new Map(); // parsed -> Map(name -> [pos])
  for (const parsed of parsedFiles) {
    const map = new Map();
    for (const m of parsed.code.matchAll(/[A-Za-z_][A-Za-z0-9_]*/g)) {
      if (!map.has(m[0])) map.set(m[0], []);
      map.get(m[0]).push(m.index);
    }
    wordPositions.set(parsed, map);
  }

  for (const group of groups.values()) {
    const { parsed, name, items } = group;
    if (name === "main" || name === "tests") continue;
    const unionEnvs = new Set();
    for (const item of items) {
      for (const e of envSet(item.cfgAsts, parsed.path)) unionEnvs.add(e);
    }

    // Collect usages: {file, pos, envs}
    const usages = [];
    for (const other of parsedFiles) {
      const sameFile = other === parsed;
      for (const pos of wordPositions.get(other).get(name) || []) {
        const before = other.code.slice(Math.max(0, pos - 24), pos);
        if (!sameFile) {
          // Cross-file: only qualified module::name or a use-import
          // naming both the module and the item.
          const qualified = new RegExp(`\\b${moduleOf(parsed.path)}\\s*::\\s*$`).test(before)
            || (moduleOf(parsed.path) === "main" && /\bcrate\s*::\s*$/.test(before))
            // Inherent methods are called as value.method() / Type::method()
            // from other modules without naming the defining module.
            || (items[0].method && /(\.|::)\s*$/.test(before));
          let imported = false;
          if (!qualified) {
            const stmtStart = Math.max(other.code.lastIndexOf(";", pos), other.code.lastIndexOf("{", pos));
            const stmt = other.code.slice(stmtStart, pos);
            imported = /\buse\b/.test(stmt)
              && new RegExp(`\\b${moduleOf(parsed.path)}\\b`).test(stmt);
          }
          if (!qualified && !imported) continue;
        } else {
          // Inside own definition (incl. recursion): not a usage.
          if (items.some((it) => pos >= it.start && pos < it.end
            && !items.some((sib) => sib !== it && pos >= sib.start && pos < sib.end))) {
            // Still counts if it is inside a *sibling variant* body:
            // handled by the check above (pos in two spans impossible
            // unless nested); plain own-span occurrences are skipped.
            const own = items.find((it) => pos >= it.start && pos < it.end);
            const inSiblingBody = items.some((sib) => sib !== own
              && pos >= sib.start && pos < sib.end);
            if (!inSiblingBody) continue;
          }
          if (/\.\s*$/.test(before) && !items[0].method) continue; // field/method of something else
          if (/\b(fn|struct|enum|const|static|type|trait|mod)\s+$/.test(before)) continue;
          if (/\b(let|mut)\s+$/.test(before)) continue; // local binding
          if (/[(,]\s*$/.test(before)
            && new RegExp(`^${name}\\s*:`).test(other.code.slice(pos))) continue; // param/field
          // A local `let name` in the enclosing item shadows the item
          // for the rest of that item (e.g. `let reg = reg_exe_path(..)`
          // in a test vs the windows-only fn reg).
          const enclosing = other.items
            .filter((it) => pos >= it.start && pos < it.end)
            .sort((a, b) => b.start - a.start)[0];
          if (enclosing) {
            const bind = [...other.code.slice(enclosing.start, pos)
              .matchAll(new RegExp(`\\blet\\s+(mut\\s+)?${name}\\b`, "g"))].pop();
            // `let ping = client.ping()` still references the item in
            // its own RHS; the shadow starts after that statement.
            if (bind && other.code.slice(enclosing.start + bind.index, pos).includes(";")) {
              continue;
            }
          }
        }
        usages.push({ file: other.path, pos, envs: envAt(other, pos) });
      }
    }

    const isTestFn = items.some((it) => it.attrs.some((a) => /^(tokio::)?test$/.test(a.text.trim())));
    const allowDead = items.some((it) => it.attrs.some((a) => /allow\([^)]*dead_code/.test(a.text)));

    // 1. Dangling reference.
    for (const usage of usages) {
      if (!isSubset(usage.envs, unionEnvs)) {
        const missing = new Set([...usage.envs].filter((e) => !unionEnvs.has(e)));
        err(usage.file, usage.pos,
          `\`${name}\` referenced where it does not exist (${envList(missing)}); ` +
          `defined for ${envList(unionEnvs) || "no environment"}`);
      }
    }
    // 2. Dead on a target (per variant).
    if (!isTestFn && !allowDead) {
      for (const item of items) {
        if (item.kind === "mod") continue;
        const itemEnvs = envSet(item.cfgAsts, parsed.path);
        const uncovered = new Set([...itemEnvs].filter(
          (e) => !usages.some((u) => u.envs.has(e))));
        if (uncovered.size > 0) {
          err(parsed.path, item.start,
            `\`${name}\` is never referenced on ${envList(uncovered)} ` +
            "(dead_code there; cfg-gate it to where it is used, e.g. " +
            "#[cfg(any(<os>, test))], or #[allow(dead_code)] if intended)");
        }
      }
    }
  }

  // 3. Rooted path literal fed to an is_absolute()-branching function.
  const absFns = new Set();
  for (const parsed of parsedFiles) {
    for (const item of parsed.items) {
      if (item.kind === "fn" && parsed.code.slice(item.start, item.end).includes(".is_absolute()")) {
        absFns.add(item.name);
      }
    }
  }
  const unixLiteral = /"(?:\/[^"]*)"/;
  const winLiteral = /"(?:[A-Za-z]:\\\\[^"]*)"|r#?"(?:[A-Za-z]:\\[^"]*)"#?/;
  for (const parsed of parsedFiles) {
    for (const fnName of absFns) {
      for (const m of parsed.code.matchAll(new RegExp(`\\b${fnName}\\s*\\(`, "g"))) {
        if (/\bfn\s+$/.test(parsed.code.slice(Math.max(0, m.index - 8), m.index))) continue;
        // Argument text from the original source (strings intact).
        let depth = 0, end = m.index;
        for (let i = parsed.code.indexOf("(", m.index); i < parsed.code.length; i++) {
          if (parsed.code[i] === "(") depth++;
          else if (parsed.code[i] === ")" && --depth === 0) { end = i; break; }
        }
        const args = parsed.src.slice(m.index, end);
        const envs = envAt(parsed, m.index);
        const oses = new Set([...envs].map((e) => ENVS[e].os));
        if (unixLiteral.test(args) && oses.has("windows")) {
          err(parsed.path, m.index,
            `unix-rooted path literal passed to ${fnName}() from code compiled on ` +
            "windows, where it is not absolute; make it host-adaptive (cfg!(windows))");
        }
        if (winLiteral.test(args) && [...oses].some((os) => os !== "windows")) {
          err(parsed.path, m.index,
            `windows-rooted path literal passed to ${fnName}() from code compiled ` +
            "off windows, where it is not absolute; make it host-adaptive (cfg!(windows))");
        }
      }
    }
    // Direct assert on a rooted literal's absoluteness, any code.
    for (const m of parsed.src.matchAll(/Path(?:::new|Buf::from)\(\s*(r#?"[^"]*"#?)\s*\)\s*\.is_absolute\(\)/g)) {
      const envs = envAt(parsed, m.index);
      const oses = new Set([...envs].map((e) => ENVS[e].os));
      if (unixLiteral.test(m[1]) && oses.has("windows")) {
        err(parsed.path, m.index, "unix-rooted literal .is_absolute() is false on windows");
      }
      if (winLiteral.test(m[1]) && [...oses].some((os) => os !== "windows")) {
        err(parsed.path, m.index, "windows-rooted literal .is_absolute() is false off windows");
      }
    }
  }

  // 4. OS-specific std paths and cfg(windows) crates stay gated.
  const gated = [
    { re: /\bstd::os::unix\b/g, ok: (os) => os === "linux" || os === "macos", what: "std::os::unix" },
    { re: /\bstd::os::windows\b/g, ok: (os) => os === "windows", what: "std::os::windows" },
    ...windowsCrates.map((crate) => ({
      re: new RegExp(`\\b${crate}\\b`, "g"), ok: (os) => os === "windows",
      what: `windows-only crate ${crate}`,
    })),
  ];
  for (const parsed of parsedFiles) {
    for (const { re, ok, what } of gated) {
      for (const m of parsed.code.matchAll(re)) {
        const envs = envAt(parsed, m.index);
        const bad = new Set([...envs].filter((e) => !ok(ENVS[e].os)));
        if (bad.size > 0) {
          err(parsed.path, m.index, `${what} referenced on ${envList(bad)}`);
        }
      }
    }
  }

  const inventory = {
    files: parsedFiles.length,
    cfgAttrs: parsedFiles.reduce((n, p) => n + p.cfgAttrCount, 0),
    gatedItems: parsedFiles.flatMap((p) => p.items
      .filter((it) => it.cfgAsts.length > 0)
      .map((it) => `${p.path}:${lineOf(p.src, it.start)} ${it.kind} ${it.name}`)),
  };
  return { errors, inventory };
}

// -------------------------------------------------------------- self-test

function selfTest() {
  const bad = (label, src, needle) => {
    const { errors } = analyze([{ path: "src/fixture.rs", src }]);
    assert.ok(errors.some((e) => e.includes(needle)),
      `${label}: expected error containing "${needle}", got: ${errors.join(" | ") || "(none)"}`);
  };
  const good = (label, src) => {
    const { errors } = analyze([{ path: "src/fixture.rs", src }]);
    assert.deepEqual(errors, [], `${label}: expected clean, got: ${errors.join(" | ")}`);
  };

  // Historical bug 1: Linux helper left ungated, used only on Linux and
  // in tests -> dead_code in the Windows clippy job.
  bad("ungated linux helper", `
fn linux_helper() -> u32 { 1 }
fn dispatch() -> u32 {
    #[cfg(target_os = "linux")]
    { linux_helper() }
    #[cfg(not(target_os = "linux"))]
    { 0 }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn t() { assert_eq!(linux_helper(), 1); assert_eq!(dispatch(), dispatch()); }
}
`, "never referenced on windows");

  // Historical bug 2: test feeds "/xdg" to is_absolute()-branching code.
  bad("xdg literal in test", `
#[cfg(any(target_os = "linux", test))]
fn entry_path(config: Option<std::path::PathBuf>) -> Option<std::path::PathBuf> {
    config.filter(|p| p.is_absolute())
}
#[cfg(target_os = "linux")]
fn go() -> Option<std::path::PathBuf> { entry_path(None) }
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn t() {
        assert!(entry_path(Some(std::path::PathBuf::from("/xdg"))).is_some());
    }
}
`, "not absolute");

  // Dangling: windows-only item referenced from ungated code.
  bad("dangling windows item", `
#[cfg(windows)]
fn windows_only() -> u32 { 1 }
fn dispatch() -> u32 { windows_only() }
`, "does not exist");

  // std::os::unix outside a unix gate.
  bad("std os unix ungated", `
fn f(p: &std::path::Path) {
    use std::os::unix::fs::PermissionsExt;
    let _ = p;
}
fn g(p: &std::path::Path) { f(p); }
`, "std::os::unix referenced on windows");

  // The fixed shapes pass: any(<os>, test) helpers, host-adaptive
  // literal, cfg-variant definitions sharing one reference.
  good("fixed shapes", `
#[cfg(any(target_os = "linux", test))]
fn linux_helper() -> u32 { 1 }
#[cfg(any(windows, test))]
fn windows_helper() -> u32 { 2 }
#[cfg(any(target_os = "linux", test))]
fn entry_path(config: Option<std::path::PathBuf>) -> Option<std::path::PathBuf> {
    config.filter(|p| p.is_absolute())
}
#[cfg(unix)]
fn restrict() {}
#[cfg(windows)]
fn restrict() {}
#[cfg(not(any(unix, windows)))]
fn restrict() {}
fn dispatch() -> u32 {
    restrict();
    #[cfg(target_os = "linux")]
    { linux_helper() }
    #[cfg(windows)]
    { windows_helper() }
    #[cfg(not(any(target_os = "linux", windows)))]
    { 0 }
}
fn main() {
    dispatch();
    #[cfg(target_os = "linux")]
    { let _ = entry_path(None); }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn t() {
        assert_eq!(linux_helper() + windows_helper(), 3);
        let xdg = if cfg!(windows) { r"C:\\xdg" } else { "/xdg" };
        assert!(entry_path(Some(std::path::PathBuf::from(xdg))).is_some());
        assert_eq!(dispatch(), dispatch());
    }
}
`);
  console.log("cfg-static self-test: ok (4 bad patterns rejected, fixed shapes pass)");
}

// -------------------------------------------------------------------- main

if (process.argv.includes("--self-test")) {
  selfTest();
} else {
  const files = fs.readdirSync(path.join(root, "src"))
    // Feature-gated native modules (#[cfg(feature = "native")] in
    // main.rs) are not part of the default build this audit models.
    .filter((f) => f.endsWith(".rs") && !["native_ui.rs", "native_client.rs"].includes(f))
    .sort()
    .map((f) => ({ path: `src/${f}`, src: fs.readFileSync(path.join(root, "src", f), "utf8") }));
  files.push({ path: "build.rs", src: fs.readFileSync(path.join(root, "build.rs"), "utf8") });

  // Windows-only crates from Cargo.toml target tables.
  const cargo = fs.readFileSync(path.join(root, "Cargo.toml"), "utf8");
  const windowsCrates = [];
  for (const m of cargo.matchAll(/\[target\.'cfg\(windows\)'\.(?:build-)?dependencies\]([\s\S]*?)(?=\n\[|$)/g)) {
    for (const dep of m[1].matchAll(/^([A-Za-z0-9_-]+)\s*=/gm)) {
      windowsCrates.push(dep[1].replace(/-/g, "_"));
    }
  }
  assert.ok(windowsCrates.length > 0, "cfg(windows) crates found in Cargo.toml");

  selfTest();
  const { errors, inventory } = analyze(files, windowsCrates);
  if (errors.length > 0) {
    console.error(`cfg-static: ${errors.length} problem(s)`);
    for (const e of errors) console.error(`  ${e}`);
    process.exit(1);
  }
  console.log(
    `cfg-static: ok (${inventory.files} files, ${inventory.cfgAttrs} cfg attrs, ` +
    `${inventory.gatedItems.length} gated items, windows crates: ${windowsCrates.join("/")})`);
}
