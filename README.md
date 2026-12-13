# Minimalist Notebook 极简生词本

> **How tiny words create remarkable fluency.**
>
> 积跬步以至千里，记录每一个在真实语境中相遇的生词。

**Minimalist Notebook** 是一款专为英语学习者打造的轻量级、无干扰生词本 Android 应用。

它由一名**文科生**借助 **AI 编程（Vibe Coding）** 独立设计与开发——没有繁杂的社交打卡与冗余弹窗，只有温暖纸质感的视觉体验与顺手的交互逻辑。

## ✨ 设计理念：为什么没有内置词库？

市面上的背单词软件大多内置了四六级、雅思、托福等庞大词表，但往往背了后面忘了前面，脱离了真实阅读语境。

**Minimalist Notebook 刻意不内置任何固定词库**。它的核心设计初衷是：**让你在阅读文章、看剧、听播客或日常学习时，随手记下真正遇到的陌生词汇**，打造一本完全属于你自己的"私人数字生词笔记本"。

## 📸 界面预览

| 首页概览 | 查词与多渠道录入 |
| :---: | :---: |
| <img src="image/home.jpg" width="240" alt="首页概览" /> | <img src="image/add_word.jpg" width="240" alt="查词与多渠道录入" /> |
| 清晰展示已收录总词数与今日待复习数量 | 支持查词录入、拍照识别、文本批量粘贴与词库导入 |

| 单词列表模式 | 单词闪卡模式 | 沉浸式复习测验 |
| :---: | :---: | :---: |
| <img src="image/word_list.jpg" width="220" alt="单词列表模式" /> | <img src="image/flashcard.jpg" width="220" alt="单词闪卡模式" /> | <img src="image/review.jpg" width="220" alt="沉浸式复习测验" /> |
| 点击单词即发音，左右滑动切换释义 | 左右滑动切词，点击卡片翻面记忆 | 英英释义测验，拼写与填空练习 |

## 🚀 详细使用指南

### 1. 四种生词录入方式

点击首页右下角的 **`+`** 按钮进入 **New Word** 页面，你可以根据不同学习场景灵活录入生词：

* **🔍 查词录入（主要方式）**：在搜索框输入英文单词（如 `serendipity`），点击 **Search** 自动获取音标、词性、英英释义及例句，一键存入生词本。

* **📷 拍照录入（Scan from Camera）**：阅读纸质书或文献遇到生词时，直接拍照识别文字并提取生词，省去手动敲字母的麻烦。

* **📋 文本录入（Batch Paste Text）**：复制一段英文文章或生词清单，批量粘贴提取，适合精读长文后集中整理生词。

* **📦 词库文件录入（Import Word Pack）**：支持直接导入整理好的词库文件，快速扩充个人笔记本。

  > #### 词库包 JSON 格式标准
  >
  > 词库包是一个 **JSON 文件**，包含可选的元数据和一个单词数组。
  >
  > **基本结构：**
  >
  > ```json
  > {
  >   "packName": "My Word Pack",
  >   "packDescription": "100 essential words for daily conversation",
  >   "packVersion": 1,
  >   "language": "en",
  >   "words": [
  >     {
  >       "word": "serendipity",
  >       "englishMeaning": "The occurrence of events by chance in a happy or beneficial way",
  >       "chineseMeaning": "意外发现的好运；机缘巧合",
  >       "sentence": "Finding that book was pure serendipity.",
  >       "note": "Commonly used in literary contexts",
  >       "audioUrl": ""
  >     }
  >   ]
  > }
  > ```
  >
  > | 字段 | 类型 | 必需 | 说明 |
  > |------|------|------|------|
  > | `packName` | string | - | 词库包名称，默认为 "Untitled Pack" |
  > | `packDescription` | string | - | 词库包简介 |
  > | `packVersion` | integer | - | 版本号，供后续兼容 |
  > | `language` | string | - | 目标语言代码（如 `en` 英语） |
  > | `words` | array | **✓** | 单词列表，每项视作新词导入（无 SM-2 字段时从头开始学习） |
  >
  > **单词对象字段：**
  >
  > | 字段 | 类型 | 必需 | 说明 |
  > |------|------|------|------|
  > | `word` | string | **✓** | 单词（不区分大小写，重复的以后者为准） |
  > | `englishMeaning` | string | - | 英英释义 |
  > | `chineseMeaning` | string | - | 中文释义 |
  > | `sentence` | string | - | 例句 |
  > | `note` | string | - | 个人备注 |
  > | `audioUrl` | string | - | 预留字段，当前由应用自动 TTS 发音，无需填写 |
  > | `level` / `easinessFactor` / `nextReviewTime` / `repetition` | 见说明 | - | SM-2 复习参数。留空则为新词，从零开始学习；填入后保持原有复习进度 |
  >
  > **简化的纯数组格式（同样支持）：**
  >
  > ```json
  > [
  >   {
  >     "word": "ephemeral",
  >     "englishMeaning": "Lasting for a very short time",
  >     "chineseMeaning": "短暂的，转瞬即逝的"
  >   }
  > ]
  > ```
  >
  > 欢迎社区贡献词库包！你可以在项目 [Releases](https://github.com/ShrimpMarsh/MinimalistNotebook/releases) 下找到精选词包，也可以自己制作 `.json` 文件分享给其他学习者。打包时只需确保 JSON 合法、`word` 字段非空即可。

### 2. 管理与记忆单词（My Word List）

在首页点击底部的 **Word List** 进入生词本，点击右上角的橙色开关可在两种视图之间自由切换：

* **列表模式（List View）**：

  * **点击单词文本即可播放标准发音**，无需寻找按钮。

  * 单个单词包含多个释义时，可直接在卡片内**左右滑动**切换查看不同词性与释义。

  * 点击卡片右上角的 **`✏️`** 图标，可随时修改单词、音标、释义、例句或补充个人自由笔记。

* **闪卡模式（Flashcard View）**：

  * 正面仅展示单词与音标，**点击单词即可发音**，帮助你脱离中文依赖进行回忆；**轻点卡片**即可翻面查看详细释义与例句。

* **通用快捷手势（两种模式均支持）**：

  * **偷看中文辅助释义**：在列表卡片或闪卡背面**长按不放**，会临时浮现中文释义供核对，松手即恢复全英沉浸环境。

  * **长按删除单词**：长按任意单词卡片并松开手指，卡片正中间会出现圆形垃圾桶图标；**再次点击该图标**（图标变红）即可确认删除，点击空白处可取消。

### 3. 每日复习与定时提醒

* **开始复习（Start Review）**：当首页日历卡片 **To Review** 显示有待复习单词时，点击 **Start Review** 进入沉浸式复习测验。系统会根据每个单词的熟练度自动匹配四种题型：

  | 题型 | 说明 | 出现阶段 |
  |------|------|---------|
  | **Forward Choice** | 看单词，选正确的英英释义 | 初学阶段（Level 0-2） |
  | **Reverse Choice** | 看释义，选对应的单词 | 巩固阶段（Level 2-3, 7-9+） |
  | **Spelling** | 看释义提示，拼写单词 | 主动回忆阶段（Level 3-5） |
  | **Fill-in-the-Blank** | 在例句空白处填入正确单词 | 语境应用阶段（Level 4-8） |

  * 答错会自动降级并在本次复习中重新排队，直到你答对为止——重试不计入熟练度变更，但降级只触发一次。记不清时可点击底部的 **I forget**，效果等同于答错。

* **每日准点弹窗提醒**：进入 **Settings → Daily Review Reminder**，开启提醒开关并拨动时间滚轮设定每日复习时间（首次开启时请允许系统的"通知"与"闹钟和提醒"权限）。即使软件未在后台运行，到点后若有待复习词汇，手机也会准时弹出系统通知提醒你。

  * **如果提醒未正常触发**：部分国产安卓系统（如澎湃 OS / MIUI、鸿蒙、ColorOS、OriginOS 等）在清理后台后会限制应用唤醒。请前往手机系统的**应用管理 → Minimalist Notebook**，手动开启**"允许自启动"**，并将省电策略设为**"无限制"（解除省电策略限制）**，同时在通知管理中确认打开**"悬浮通知 / 横幅"**，即可确保准时弹窗。

* **数据备份与恢复**：在 **Settings** 中点击 **Export Data**，可将全部生词导出为 JSON 文件保存到本地（包含单词熟练度、难度系数等完整数据），更换设备时通过首页的 **Import** 按钮恢复。

## 🧠 复习算法

复习引擎基于 **SM-2 间隔重复算法** 改良设计，核心特点：

* **自适应题型**：每个单词的题型随熟练度动态变化——从选择题逐步过渡到拼写与填空，保证练习质量。
* **智能间隔**：熟练度越高的单词间隔越长（从 1 天到最长 365 天），不浪费任何一次复习。
* **分级降级**：答错后根据当前熟练度分档降级，不会重置归零，保留已有的学习积累。
* **重试机制**：答错的单词在本次复习中重新排队，不限次数，直到答对方可离开。重试正确不改变熟练度。

## 🛠️ 技术栈与说明

* **开发语言**：Kotlin

* **UI 框架**：Jetpack Compose（Material 3）

* **本地存储**：Room Database + DataStore Preferences

* **后台定时**：AlarmManager + BroadcastReceiver（纯本地实现，无需依赖 Google Play 服务）

* **开源协议**：[MIT License](LICENSE) — 免费开源，永久无广告。

## ⭐ 支持项目 & 反馈

这是一个由独立开发者从零摸索完成的作品。如果 **Minimalist Notebook** 对你的英语学习有一点点帮助，欢迎在项目右上角点亮一颗 **Star ⭐**，你的鼓励是我持续更新的最大动力！

如有问题、建议或想法，欢迎在 [Issues](https://github.com/ShrimpMarsh/MinimalistNotebook/issues) 提交反馈。🙌