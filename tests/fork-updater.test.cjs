"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const source = fs.readFileSync(path.join(__dirname, "../app/src/main/java/dev/homedroid/Updater.kt"), "utf8");

test("APK updates are scoped to the Brazilian fork", () => {
  assert.match(source, /private const val REPO = "socrateslever1\/homedroid"/);
  assert.match(source, /api\.github\.com\/repos\/\$REPO\/releases/);
});

test("APK installation rejects missing and mismatched signing certificates", () => {
  assert.match(source, /if \(theirs\.isEmpty\(\) \|\| ours\.isEmpty\(\) \|\| theirs != ours\) throw IOException/);
});

test("automatic updates are staged and validated before user-triggered installation", () => {
  const prefetch=source.slice(source.indexOf("private fun prefetchLatest"),source.indexOf("private fun downloadVerified"));
  assert.match(prefetch,/downloadVerified\(ctx, selected, partial\)/);
  assert.match(prefetch,/partial\.renameTo\(staged\)/);
  assert.doesNotMatch(prefetch,/install\(ctx,/);
  assert.match(source,/UpdateDownloadCore\.verify\(apk, size, expected\)/);
  assert.match(source,/validateApk\(ctx, apk, selected\.optString\("version"\)\)/);
  assert.match(source,/CHECK_EVERY_MS = 15 \* 60_000L/);
});
