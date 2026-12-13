import { readFileSync } from 'fs';
import { join, dirname } from 'path';
import { fileURLToPath } from 'url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const wordpacksDir = join(__dirname, '..', 'wordpacks');

// Check grief duplicate in Literature
const lit = JSON.parse(readFileSync(join(wordpacksDir, 'Reading-Companion-Literature.json'), 'utf8'));
const griefIndices = lit.words.map((w, i) => w.word.toLowerCase() === 'grief' ? i : -1).filter(i => i >= 0);
for (const idx of griefIndices) {
  console.log(`Index ${idx}:`, JSON.stringify(lit.words[idx], null, 2));
}

// Check Phrasal index 81 - is wrap_up repeated?
const pv = JSON.parse(readFileSync(join(wordpacksDir, 'Phrasal-Verbs-v1.json'), 'utf8'));
console.log(`\nPhrasal verbs last 5 words:`);
for (let i = pv.words.length - 5; i < pv.words.length; i++) {
  console.log(`  ${i}. ${pv.words[i].word}`);
}