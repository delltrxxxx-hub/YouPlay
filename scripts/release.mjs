// Publishes dist/ to a GitHub release v<version> (needs the GitHub CLI, logged in).
// Every release carries both the Windows installer and the Android APK, so every installed copy
// (including older Android versions that only look at the latest release) can update.
//   npm run release -- "notes"          → "YouPlay <v>" (stable)
//   npm run release -- --beta "notes"   → "YouPlay <v> Beta" (still a normal release: installed copies update from "latest")
import { readFileSync, existsSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
const v = JSON.parse(readFileSync('package.json', 'utf8')).version;
const args = process.argv.slice(2), beta = args.includes('--beta');
const title = `YouPlay ${v}` + (beta ? ' Beta' : '');
const notes = args.find((a) => !a.startsWith('--')) || title;
const files = [`dist/YouPlay-Setup-${v}.exe`, 'dist/latest.yml', `dist/YouPlay-Android-${v}.apk`];
for (const f of files) if (!existsSync(f)) throw new Error('missing ' + f + ' — run npm run build and npm run build:android first');
execFileSync('gh', ['release', 'create', `v${v}`, ...files, '--title', title, '--notes', notes], { stdio: 'inherit' });
