import { readFileSync, writeFileSync, readdirSync } from 'fs';
import { join, dirname } from 'path';
import { fileURLToPath } from 'url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const wordpacksDir = join(__dirname, '..', 'wordpacks');

const files = readdirSync(wordpacksDir).filter(f => f.endsWith('.json'));

for (const file of files) {
  const path = join(wordpacksDir, file);
  const raw = readFileSync(path, 'utf8');
  let obj;
  try { obj = JSON.parse(raw); } catch (e) { console.log(`\n❌ ${file}: INVALID JSON — ${e.message}`); continue; }

  const words = obj.words || [];
  console.log(`\n=== ${file} ===`);
  console.log(`  Total words: ${words.length}`);
  console.log(`  packVersion: ${obj.packVersion}`);

  // Check for duplicate words (case-insensitive)
  const seen = new Map();
  const dups = [];
  for (let i = 0; i < words.length; i++) {
    const w = (words[i].word || '').toLowerCase().trim();
    if (seen.has(w)) {
      dups.push({ word: w, firstIdx: seen.get(w), secondIdx: i });
    } else {
      seen.set(w, i);
    }
  }
  if (dups.length > 0) {
    console.log(`  ❌ Duplicates: ${dups.length}`);
    for (const d of dups) {
      console.log(`      #${d.firstIdx} and #${d.secondIdx}: "${d.word}"`);
    }
  } else {
    console.log(`  ✅ No duplicates`);
  }

  // Check for empty word fields
  const emptyWords = words.filter(w => !w.word || !w.word.trim());
  if (emptyWords.length > 0) {
    console.log(`  ❌ ${emptyWords.length} empty word(s) at indices: ${emptyWords.map((_, i) => words.indexOf(emptyWords[i])).join(', ')}`);
  } else {
    console.log(`  ✅ No empty words`);
  }

  // Check for missing englishMeaning
  const noMeaning = words.filter(w => !w.englishMeaning || !w.englishMeaning.trim());
  if (noMeaning.length > 0) {
    console.log(`  ❌ ${noMeaning.length} word(s) missing englishMeaning: ${noMeaning.map(w => w.word).join(', ')}`);
  } else {
    console.log(`  ✅ All have englishMeaning`);
  }

  // Check spacing consistency (leading/trailing spaces in any field)
  let spacingIssues = 0;
  for (const w of words) {
    for (const key of ['word', 'englishMeaning', 'chineseMeaning', 'sentence']) {
      if (typeof w[key] === 'string' && (w[key] !== w[key].trim())) {
        spacingIssues++;
        if (spacingIssues <= 5) console.log(`  ⚠️  Spacing issue: word="${w.word}" field="${key}" has leading/trailing spaces`);
      }
    }
  }
  if (spacingIssues > 0) {
    console.log(`  ⚠️  Total spacing issues: ${spacingIssues}`);
  } else {
    console.log(`  ✅ No spacing issues`);
  }

  // Count word count target
  if (file.includes('Starter')) {
    console.log(`  Target: 50 words — actual: ${words.length}`);
  } else {
    console.log(`  Target: 100 words — actual: ${words.length}`);
  }
}