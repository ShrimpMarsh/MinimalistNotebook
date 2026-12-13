import { readFileSync, writeFileSync } from 'fs';
import { join, dirname } from 'path';
import { fileURLToPath } from 'url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const wordpacksDir = join(__dirname, '..', 'wordpacks');

// --- 1. Reading-Companion-News.json: 110→100. Remove last 10 ---
const news = JSON.parse(readFileSync(join(wordpacksDir, 'Reading-Companion-News.json'), 'utf8'));
const removedNews = news.words.splice(100, 10); // indices 100-109
console.log(`News: ${news.words.length} words (removed: ${removedNews.map(w => w.word).join(', ')})`);

// --- 2. Reading-Companion-Literature.json: 105→100. Remove grief dup (#91) + last 5 (#100-104) ---
const lit = JSON.parse(readFileSync(join(wordpacksDir, 'Reading-Companion-Literature.json'), 'utf8'));
// Remove index 91 (second grief) first, then last 5
const grief2 = lit.words.splice(91, 1);
console.log(`Lit: removed grief dup at idx 91: ${grief2[0].word}`);
const removedLit = lit.words.splice(95, 5); // now 104 total, last 5 start at 95
console.log(`Lit: ${lit.words.length} words (removed: ${removedLit.map(w => w.word).join(', ')})`);

// --- 3. Reading-Companion-Academic.json: 96→100. Add 4 words ---
const acad = JSON.parse(readFileSync(join(wordpacksDir, 'Reading-Companion-Academic.json'), 'utf8'));
const newWords = [
  {
    word: "stipulate",
    englishMeaning: "To specify or demand something as a condition of an agreement",
    chineseMeaning: "规定\n约定",
    sentence: "The contract stipulates that payment must be made within 30 days.",
    note: ""
  },
  {
    word: "extrapolate",
    englishMeaning: "To extend or project information from known data to draw conclusions about unknown areas",
    chineseMeaning: "推断\n推测",
    sentence: "We can extrapolate future trends from the current data.",
    note: ""
  },
  {
    word: "corroborate",
    englishMeaning: "To confirm or support a statement, theory, or finding with evidence",
    chineseMeaning: "证实\n支持",
    sentence: "The witness testimony corroborated the police officer's report.",
    note: ""
  },
  {
    word: "elucidate",
    englishMeaning: "To make something clear or explain it in detail",
    chineseMeaning: "阐明\n解释",
    sentence: "The professor elucidated the complex theory with simple examples.",
    note: ""
  }
];
acad.words.push(...newWords);
console.log(`Academic: ${acad.words.length} words (added: ${newWords.map(w => w.word).join(', ')})`);

// --- 4. Phrasal-Verbs-v1.json: 101→100. Remove weigh_up (#99) ---
const pv = JSON.parse(readFileSync(join(wordpacksDir, 'Phrasal-Verbs-v1.json'), 'utf8'));
const removedPv = pv.words.splice(99, 1);
console.log(`Phrasal: ${pv.words.length} words (removed: ${removedPv[0].word})`);

// --- Write back (with sorted words for readability) ---
news.packVersion = 2;
writeFileSync(join(wordpacksDir, 'Reading-Companion-News.json'), JSON.stringify(news, null, 2) + '\n', 'utf8');
console.log('  → Saved Reading-Companion-News.json');

lit.packVersion = 2;
writeFileSync(join(wordpacksDir, 'Reading-Companion-Literature.json'), JSON.stringify(lit, null, 2) + '\n', 'utf8');
console.log('  → Saved Reading-Companion-Literature.json');

acad.packVersion = 2;
writeFileSync(join(wordpacksDir, 'Reading-Companion-Academic.json'), JSON.stringify(acad, null, 2) + '\n', 'utf8');
console.log('  → Saved Reading-Companion-Academic.json');

pv.packVersion = 2;
writeFileSync(join(wordpacksDir, 'Phrasal-Verbs-v1.json'), JSON.stringify(pv, null, 2) + '\n', 'utf8');
console.log('  → Saved Phrasal-Verbs-v1.json');

// --- Audit again ---
console.log('\n=== Final Audit ===');
for (const f of ['Starter-50-v1.json', 'Reading-Companion-News.json', 'Reading-Companion-Academic.json', 'Reading-Companion-Literature.json', 'Phrasal-Verbs-v1.json']) {
  const obj = JSON.parse(readFileSync(join(wordpacksDir, f), 'utf8'));
  const words = obj.words || [];
  const seen = new Set();
  const dups = words.filter(w => {
    const lc = (w.word || '').toLowerCase().trim();
    if (seen.has(lc)) return true;
    seen.add(lc);
    return false;
  });
  console.log(`${f}: ${words.length} words${dups.length > 0 ? ` ❌ ${dups.length} duplicates: ${dups.map(d => d.word)}` : ' ✅'}`);
}