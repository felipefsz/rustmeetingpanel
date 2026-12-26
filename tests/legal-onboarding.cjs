// Bloco 34: onboarding congregação + termos/privacidade versionados +
// licenças (painel e APK). Static contract: one terms version everywhere,
// gate wired on both, PT/EN texts present, acceptance persisted server-side
// (PC-only) and on-device (Android), licenses listed.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (rel) => fs.readFileSync(path.join(root, rel), "utf8");

const legalJs = read("src/web/legal.js");
const version = legalJs.match(/TERMS_VERSION = "([\d.-]+)"/)?.[1];
assert(version, "TERMS_VERSION in legal.js");
assert(read("docs/TERMS.md").includes(version), "TERMS.md version matches");
assert(
  read("apps/android-native/app/src/main/java/com/example/core/Legal.kt").includes(
    `TERMS_VERSION = "${version}"`,
  ),
  "Android Legal.TERMS_VERSION matches panel",
);

// Panel: assets hooked, gate + congregation step + licenses + settings entry.
const panelHtml = read("src/web/panel.html");
assert(panelHtml.includes("/legal.js") && panelHtml.includes("/legal.css"));
for (const needle of [
  "legalTermsVersion",
  "onboardingDone",
  "congregationSearch",
  "legalSettingsEntry",
  "LICENSES",
]) {
  assert(legalJs.includes(needle), `legal.js: ${needle}`);
}

// Server: defaults, validation, reset preserves, remote cannot set it.
assert(read("src/store.rs").includes('"legalTermsVersion": ""'));
const update = read("src/update.rs");
assert(update.includes('settings["legalTermsVersion"]'));
assert(update.includes('"legalTermsVersion", "onboardingDone"'), "reset preserves acceptance");
const remoteKeys = update.match(/REMOTE_SETTINGS_KEYS[^=]*=\s*&\[([\s\S]*?)\];/)?.[1] || "";
assert(!remoteKeys.includes("legalTermsVersion"), "terms acceptance is PC-only");

// i18n PT/EN parity for legal keys.
const pt = JSON.parse(read("src/web/i18n/pt-BR.json")).keys;
const en = JSON.parse(read("src/web/i18n/en-US.json")).keys;
const legalKeys = Object.keys(pt).filter((k) => k.startsWith("legal"));
assert(legalKeys.length >= 25, `legal keys: ${legalKeys.length}`);
for (const key of legalKeys) {
  assert(en[key] && en[key] !== pt[key], `EN translation differs: ${key}`);
}
assert(pt.legalTermsBody.includes("não é produto oficial") || pt.legalTermsBody.includes("Não é produto oficial"));
assert(en.legalTermsBody.includes("not an official product"));

// Android: gate route, persistence, congregation slide, More entry, strings.
const vm = read("apps/android-native/app/src/main/java/com/example/MainViewModel.kt");
assert(vm.includes("ShellRoute.LegalGate") && vm.includes("needsAcceptance"));
assert(vm.includes("pendingLegalDeepLink"), "deep link waits for acceptance");
assert(read("apps/android-native/app/src/main/java/com/example/data/DeviceStorage.kt")
  .includes("accepted_terms_version_v1"));
assert(read("apps/android-native/app/src/main/java/com/example/ui/OnboardingScreen.kt")
  .includes("SlideFourCongregation"));
assert(read("apps/android-native/app/src/main/java/com/example/ui/remote/RemoteMoreTab.kt")
  .includes("more_legal_button"));
const stringsPt = read("apps/android-native/app/src/main/res/values/strings.xml");
const stringsEn = read("apps/android-native/app/src/main/res/values-en/strings.xml");
for (const name of ["legal_terms_body", "legal_privacy_body", "legal_licenses_intro", "onboarding_4_body"]) {
  assert(stringsPt.includes(`name="${name}"`), `PT string ${name}`);
  assert(stringsEn.includes(`name="${name}"`), `EN string ${name}`);
}

console.log(`legal-onboarding ok (terms ${version}, ${legalKeys.length} panel keys)`);
