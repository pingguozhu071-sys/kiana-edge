# ASMR Player - Android 音声/ビデオプレイヤー

DLsite Sound公式アプリを参考にした、エンタープライズ級のローカルASMR音声・ビデオプレイヤー。

## 機能一覧

### コア再生機能
- **音声再生**: MP3, AAC, M4A, FLAC, WAV, OGG, OPUS, M4B対応
- **ビデオ再生**: MP4, MKV, AVI, WebM, MOV, 3GP対応
- **バックグラウンド再生**: MediaSessionServiceによる通知バー制御
- **続きから再生**: 最後の再生位置を自動保存・復元
- **再生速度制御**: 0.25x〜4.0xの速度調整
- **リピートモード**: オフ / 1曲リピート / 全曲リピート
- **シャッフル再生**: ランダム再生順序

### ASMR専用機能
- **スリープタイマー**: 15/30/45/60分プリセット + カスタム時間
  - 最後の30秒間でフェードアウト
  - 音量を自動的に徐々に下げる
- **ASMR専用イコライザー**: 6つのプリセット
  - Flat / Bass Boost / Vocal / ASMR Soft / ASMR Deep / Sleep
  - バンド別周波数調整
  - 低音ブースト & バーチャライザー
- **A-Bループ**: 任意の区間をループ再生
  - A地点・B地点を個別設定
  - ワンタップでトグル
- **ブックマーク**: 任意の位置にラベル付きマーカー
- **クリップ作成**: 音声の一部を切り出して保存
- **波形ビジュアライザー**: リアルタイム波形表示

### ライブラリ管理
- **フォルダインポート**: SAFによる安全なファイルアクセス
- **メタデータ抽出**: タイトル、アーティスト、アルバム、長さ、ビットレート
- **検索**: 300msデバウンス付き高速検索
- **ソート**: タイトル順 / 追加日順 / 最近再生順
- **お気に入り**: ワンタップで登録
- **プレイリスト**: カスタムプレイリスト作成・管理

### UI/UX
- **Material 3 デザイン**: ダーク/ライト/システム準拠テーマ
- **Jetpack Compose**: 完全宣言的UI
- **アニメーション**: 画面遷移、波形アニメーション
- **プライバシーロック**: ロック画面でカバー画像を非表示

## 技術スタック

| カテゴリ | 技術 |
|---------|------|
| UI | Jetpack Compose + Material 3 |
| メディア再生 | Media3 / ExoPlayer 1.4.1 |
| データベース | Room 2.6.1 |
| DI | Hilt 2.52 |
| 画像読み込み | Coil 2.7.0 |
| 設定保存 | DataStore Preferences |
| ナビゲーション | Navigation Compose 2.8.2 |
| 非同期処理 | Kotlin Coroutines 1.9.0 |
| テスト | JUnit4, MockK, Turbine, Truth, Robolectric |

## アーキテクチャ

```
┌─────────────────────────────────────┐
│            UI Layer (Compose)        │
│  LibraryScreen  PlayerScreen  etc.  │
├─────────────────────────────────────┤
│         ViewModel Layer (Hilt)       │
│  LibraryViewModel  PlayerViewModel  │
├─────────────────────────────────────┤
│        Player Layer (Singleton)      │
│  PlayerManager  EqualizerManager    │
│  SleepTimerManager  ABLoopManager   │
├─────────────────────────────────────┤
│         Data Layer (Room)            │
│  MediaRepository  SettingsRepository│
│  DAO  Entity  Database              │
├─────────────────────────────────────┤
│       Service Layer (Media3)         │
│  PlaybackService (MediaSessionService)│
└─────────────────────────────────────┘
```

## ビルド方法

### 必要環境
- Android Studio Hedgehog (2023.1.1) 以上
- JDK 17
- Android SDK 34 (compileSdk)
- Min SDK 26 (Android 8.0)

### 手順
```bash
# 1. リポジトリをクローン
git clone <repository-url>
cd ASMRPlayer

# 2. local.propertiesを作成
echo "sdk.dir=/path/to/your/Android/Sdk" > local.properties

# 3. Gradle Wrapperを生成（初回のみ）
gradle wrapper --gradle-version 8.9

# 4. ビルド
./gradlew assembleDebug

# 5. テスト実行
./gradlew test

# 6. APKインストール
./gradlew installDebug
```

## プロジェクト構成

```
ASMRPlayer/
├── app/src/main/kotlin/com/asmrplayer/
│   ├── AsmrPlayerApp.kt          # Application class
│   ├── MainActivity.kt           # Single Activity
│   ├── data/
│   │   ├── db/                   # Room database, entities, DAOs
│   │   └── repository/           # Media & Settings repositories
│   ├── service/
│   │   └── PlaybackService.kt    # MediaSessionService
│   ├── player/
│   │   ├── PlayerManager.kt      # Playback state management
│   │   ├── SleepTimerManager.kt  # Sleep timer with fade-out
│   │   ├── EqualizerManager.kt   # ASMR equalizer
│   │   └── ABLoopManager.kt      # A-B loop
│   ├── ui/
│   │   ├── theme/                # Material 3 theme
│   │   ├── navigation/           # Compose Navigation
│   │   ├── screens/              # Library, Player, Settings, etc.
│   │   └── components/            # Reusable UI components
│   ├── util/                     # Utilities
│   └── di/                       # Hilt DI module
├── app/src/test/                 # Unit tests
├── app/src/main/res/             # Resources
└── gradle/libs.versions.toml     # Version catalog
```

## ライセンス

このプロジェクトは個人利用向けです。
