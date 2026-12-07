#!/usr/bin/env node
// Line-oriented bridge used by the Kotlin integration tests: loads the patched
// app asset exactly as the Android WebView does (it assigns window.Algebrite),
// then answers one Algebrite command per stdin line with one JSON line on stdout.
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const readline = require('readline');

const asset = process.argv[2] || path.join(__dirname, '../app/src/main/assets/algebrite.js');
const sandbox = { window: {}, console };
vm.createContext(sandbox);
vm.runInContext(fs.readFileSync(asset, 'utf8'), sandbox, { filename: asset });
const Algebrite = sandbox.window.Algebrite;

const rl = readline.createInterface({ input: process.stdin });
rl.on('line', (line) => {
  let out;
  try {
    out = String(Algebrite.run(JSON.parse(line)));
  } catch (e) {
    out = 'Stop: ' + e.message;
  }
  process.stdout.write(JSON.stringify(out) + '\n');
});
