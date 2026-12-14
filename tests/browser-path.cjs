"use strict";

const fs = require("node:fs");

// CHROME_PATH wins; otherwise use an installed Chrome/Chromium when present
// (Windows first, then common Linux locations); otherwise return undefined so
// Playwright falls back to its bundled Chromium.
const CANDIDATES = [
  "C:/Program Files/Google/Chrome/Application/chrome.exe",
  "C:/Program Files (x86)/Google/Chrome/Application/chrome.exe",
  "/usr/bin/chromium",
  "/usr/bin/chromium-browser",
  "/usr/bin/google-chrome",
  "/usr/bin/google-chrome-stable"
];

function chromeExecutable() {
  if (process.env.CHROME_PATH) return process.env.CHROME_PATH;
  return CANDIDATES.find((candidate) => fs.existsSync(candidate));
}

module.exports = { chromeExecutable };
