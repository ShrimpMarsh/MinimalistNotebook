import { readFileSync, writeFileSync, readdirSync } from 'fs';
import { join, dirname } from 'path';
import { fileURLToPath } from 'url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const wordpacksDir = join(__dirname, '..', 'wordpacks');

function listWords(file) {
  const path = join(wordpacksDir, file);
  const obj = JSON.parse(readFileSync(path, 'utf8'));
  const words = obj.words || [];
  console.log(`\n=== ${file} (${words.length} words) ===`);
  words.forEach((w, i) => {
    const meaning = (w.englishMeaning || '').split('\n')[0].substring(0, 40);
    console.log(`  ${i}. ${w.word} — ${meaning}`);
  });
}

// Only list the non-standard ones
for (const f of ['Reading-Companion-News.json', 'Reading-Companion-Academic.json', 'Reading-Companion-Literature.json', 'Phrasal-Verbs-v1.json']) {
  listWords(f);
}