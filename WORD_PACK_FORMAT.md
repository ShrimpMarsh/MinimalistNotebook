# Word Pack Format

Word packs are JSON files that can be imported into MinimalistNotebook.
You can download packs from the [releases page](https://github.com/YOUR_USERNAME/MinimalistNotebook/releases) or create your own.

## Format

```json
{
  "packName": "CET-4高频词汇",
  "packDescription": "Common words for CET-4 exam",
  "packVersion": 1,
  "words": [
    {
      "word": "abandon",
      "englishMeaning": "to leave completely and finally",
      "chineseMeaning": "放弃，遗弃",
      "sentence": "They had to abandon the project due to lack of funds."
    }
  ]
}
```

## Fields

| Field | Required | Description |
|-------|----------|-------------|
| `packName` | Yes | Name shown during import preview |
| `packDescription` | No | Optional description of the pack |
| `packVersion` | No | Version number for future updates |
| `words` | Yes | Array of word objects |

### Word Object Fields

| Field | Required | Description |
|-------|----------|-------------|
| `word` | Yes | The word (must be non-empty) |
| `englishMeaning` | No | English definition(s), separated by newline |
| `chineseMeaning` | No | Chinese translation |
| `sentence` | No | Example sentence. Use `|||` to separate the sentence from personal notes (e.g. `"This is an example.|||my note"`) |

## Notes

- Duplicate words within a pack: later occurrence overwrites earlier one.
- Words that already exist in your notebook will be skipped during import.
- Audio is **not** included in the pack file. The app will fetch pronunciation from the web automatically when you tap a word.
- Encoding: UTF-8 only.

## Tips for Creating Your Own Pack

1. Use any text editor to create a `.json` file with the structure above.
2. Make sure the file is valid JSON — you can validate at [jsonlint.com](https://jsonlint.com).
3. Save the file to your phone and open it in the app via **"Import from File"** on the Add Word screen.