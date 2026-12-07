#!/usr/bin/env node
// Builds app/src/main/assets/algebrite.js from the pinned npm release of Algebrite
// (MIT licence), applying the small behavioural patches PureCalc relies on.
// Every patch must match exactly once, so an Algebrite upgrade that moves the
// code fails loudly instead of silently shipping an unpatched engine.
'use strict';
const fs = require('fs');
const path = require('path');

const src = path.join(__dirname, 'node_modules/algebrite/dist/algebrite.bundle-for-browser.js');
const outDir = path.join(__dirname, '../app/src/main/assets');
const outFile = path.join(outDir, 'algebrite.js');
const licenceSrc = path.join(__dirname, 'node_modules/algebrite/LICENSE');

const patches = [
  {
    name: 'inner(): treat non-tensor operands as scalars so dot(a,b) == a*b',
    find:
      '    if (istensor(p1) && istensor(p2)) {\n' +
      '      inner_f();\n' +
      '    } else {\n',
    replace:
      '    if (istensor(p1) && istensor(p2)) {\n' +
      '      inner_f();\n' +
      '    } else if (!istensor(p1) || !istensor(p2)) {\n' +
      '      // PureCalc patch: a scalar (number or symbol) times anything is ordinary multiplication\n' +
      '      push(p1);\n' +
      '      push(p2);\n' +
      '      multiply();\n' +
      '      restore();\n' +
      '      return;\n' +
      '    } else {\n',
  },
  {
    name: 'Eval_product(): use the matrix product rather than element-wise multiplication',
    find:
      '      if (DEBUG) {\n' +
      '        console.log("product - factor 1: " + stack[tos - 1].toString());\n' +
      '        console.log("product - factor 2: " + stack[tos - 2].toString());\n' +
      '      }\n' +
      '      multiply();\n',
    replace:
      '      if (DEBUG) {\n' +
      '        console.log("product - factor 1: " + stack[tos - 1].toString());\n' +
      '        console.log("product - factor 2: " + stack[tos - 2].toString());\n' +
      '      }\n' +
      '      inner(); // PureCalc patch: iterated product of matrices is the matrix product\n',
  },
];

function countOccurrences(haystack, needle) {
  let count = 0;
  let idx = haystack.indexOf(needle);
  while (idx !== -1) {
    count++;
    idx = haystack.indexOf(needle, idx + needle.length);
  }
  return count;
}

let code = fs.readFileSync(src, 'utf8');
for (const p of patches) {
  const n = countOccurrences(code, p.find);
  if (n !== 1) {
    console.error(`Patch "${p.name}" matched ${n} times, expected exactly 1.`);
    process.exit(1);
  }
  code = code.replace(p.find, p.replace);
  console.log(`applied: ${p.name}`);
}

const version = require('algebrite/package.json').version;
const header =
  `/* Algebrite ${version} - https://github.com/davidedc/Algebrite - MIT licence (see algebrite-LICENSE.txt).\n` +
  ' * Patched for PureCalc by engine-tests/build-algebrite-asset.js:\n' +
  patches.map((p) => ` *  - ${p.name}\n`).join('') +
  ' */\n';

fs.mkdirSync(outDir, { recursive: true });
fs.writeFileSync(outFile, header + code);
fs.copyFileSync(licenceSrc, path.join(outDir, 'algebrite-LICENSE.txt'));
console.log(`wrote ${path.relative(process.cwd(), outFile)} (${(header.length + code.length) / 1024 | 0} KiB)`);
