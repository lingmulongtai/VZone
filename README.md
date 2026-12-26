# VZone

超リアルな 3D 物理挙動・フォトリアル描写・V 入賞のロマンを突き詰めるネイティブ Android パチンコアプリ。

既存の「実機演出移植系」で簡略化されがちな**鋼球の 3D 物理・真鍮釘の 0.1 mm 単位の挙動・バネのムラ・クルーン／役物での玉の粘り・前面ガラス越しの質感・金属衝突音・ハンドル触覚**を本気で作り込みます。

## コンセプト & リアリティの柱

1. **実寸 3D 物理（C++20 NDK）**
   - パチンコ玉: 直径 `11.0 mm`、質量 `5.5 g` のクローム鋼球
   - 盤面傾き: 垂直から約 `4.5°` 後傾、前面ガラス板との狭いクリアランス内での 3D（2.5D）跳ね返りとスピン
   - `480 Hz` 固定サブステップ + CCD（連続衝突検出）で高速射出でも釘すり抜けゼロ
   - 発射ソレノイドの無段階ストローク + 実機特有の微小な発射ムラ（ブッコミ狙い／チョロ打ち／右打ちが成立）
   - 釘（命釘・道釘・ワープ・風車・寄り釘）と役物（クルーン・羽根・回転体・V ゾーン）の精密ジオメトリ
2. **フォトリアル PBR 描画（Google Filament / Vulkan & GLES 3）**
   - HDR 環境マップ（IBL）映り込みの鏡面鋼球、真鍮釘のメタリック光沢、クリアアクリル盤面、前面ガラスの微細な反射
   - 筐体 LED のブルーム発光・中央液晶ユニット・透過役物
3. **低遅延・物理連動サウンド（Oboe C++）**
   - 衝突速度・接触材質（鋼球×真鍮釘 / 鋼球×鋼球 / 鋼球×ガラス / 鋼球×アクリル）に応じたリアルタイム金属音響合成 & マルチレイヤー SE
   - 入賞音・先バレ・V 入賞キュイン・大当たりサウンド
4. **触覚フィードバック（Android Haptics）**
   - `VibrationEffect.Composition` によるハンドル打ち出しの微振動・入賞の衝撃・V 入賞 / 激アツバイブ

## 技術アーキテクチャ

- **UI / App Shell**: Kotlin + Jetpack Compose（ダーク基調の最小限 HUD、無段階タッチハンドル、データランプ、釘調整ラボモード）
- **3D Rendering**: Google Filament（Maven Central、Vulkan / OpenGL ES 3.0）
- **Physics & Audio Engine**: C++20 via Android NDK + CMake（480 Hz 物理シミュレーション + Oboe 低遅延オーディオ）
- **Target**: Android 10+ (`minSdk 29`, `targetSdk 35`)、60 / 120 fps

## 実装済み機能（v1.0.0 — 全12機種パチンコ島）

- [x] **Phase 1–4 完了 & v1.0.0 グランドリリース**
  - **12機種の専用3D筐体・専用落下役物・専用CNC彫刻PUSH・2048px盤面・専用液晶ビジュアル**:
    1. `e Re:鬼がかり 2`（1/349 · ST163 · 77% · 最大12,000発）
    2. `e 蒼穹のヴァルキリー IMPACT`（1/319.7 · ST163 · 81%）
    3. `P 黄金騎士 牙狼・極限 GOLD`（1/319.7 · 81% · 最大9,000発）
    4. `P 大海物語・トロピカル PARADISE`（1/319.7 · 魚群予告搭載）
    5. `P 電脳絶唱・サイバーギア ∞`（1/319.7 · サイバー絶唱RUSH）
    6. `P 羽根モノ・V-ZONE クラシック`（物理64°機械羽根＋実3D 3穴クルーン物理V入賞）
    7. `e 覇王・北斗拳王 BATTLE`（1/319.7 · ST128 · 84% · 最大4,500発）
    8. `P 怪盗ルパン・トリガー GOLD`（1/319.7 · ST100 · 81.1% · 最大4,500発）
    9. `e 戦国・天下無双 斬`（1/319.7 · ST130 · 82.05% · 二刀ミラー鋼抜刀ギミック）
    10. `e 蒼星・アークエンジェル ∞`（1/319.7 · ST150 · 88.16% LT · 最大9,000発）
    11. `P 雷神・サンダーボルト GOD`（1/319.7 · ST120 · 84.5% LT · 最大7,500発）
    12. `e V-ZONE 龍凰・ミレニアム Ω`（1/319.7 · ST160 · 90.0% LT · 最大10,500発）
  - **C++20 480 Hz 厳密3D物理**: φ11.0 mm 鋼球・旋盤断面一致 3.60 mm 真鍮釘頭 3D 接触・6枚羽根風車・右打ちスルー/電チュー/アタッカー・羽根モノ機械羽根＆3穴クルーン（ホスト C++20 物理テスト 11/11 自動検証）
  - **Oboe 低遅延リアルタイム生シンセ（全12ジャンル独立ジュークボックス）**: `std::exp` ゼロ・ロックフリー・ゼロ確保・24ボイス専用SEバンク・独立BGM/SEミキサー・実機サウンドテスト（ホスト C++20 音声＆弱参照ライフサイクル回帰テスト 7/7 自動検証）
  - **マルチマテリアル3D PBR造形 & マクロ工業表現**: 可動クリスタル翼・12連ファセット側面ダイヤ・CNCマウンティングフランジ＋マイクロビス4本・16面カット3D `START` 宝石・28°釘調整ラボ（0.1 mm 刻み）・ジャイロ連動強化ガラス光学・5層3Dベベル金縁LCD図柄・実測FPS/P95診断・GitHub Releases アプリ内自動アップデータ

## ビルド & テスト

```bash
# Android APK ビルド & JUnit テスト（3D水密メッシュ検証・スペック数学検証含む）
./gradlew assembleDebug testDebugUnitTest

# C++20 物理エンジン単体・弾道スイープテスト（11/11）
c++ -std=c++20 -O2 -Wall -Wextra -Wshadow -Werror \
  app/src/main/cpp/board_layout.cpp \
  app/src/main/cpp/physics_world.cpp \
  app/src/main/cpp/tests/physics_tests.cpp \
  -I app/src/main/cpp -o /tmp/vzone_physics_tests && /tmp/vzone_physics_tests

# C++20 Oboe リアルタイムDSP・ミュート・ライフサイクル回帰テスト（7/7, -DNDEBUG 有効）
c++ -std=c++20 -O2 -DNDEBUG -Wall -Wextra -Wshadow -Werror -DVZONE_HOST_AUDIO_TEST \
  app/src/main/cpp/audio_engine.cpp \
  app/src/main/cpp/tests/audio_tests.cpp \
  -I app/src/main/cpp -o /tmp/vzone_audio_tests && /tmp/vzone_audio_tests
```
