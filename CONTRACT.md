# CONTRACT（全担当が守る約束）

MOD: Minecraft 26.2 / Fabric。mod id `legobuild`、表示名 `3c_Lego Building`、jar 名 `3c_lego_building-<ver>.jar`。
Java パッケージ: `amaguri.lego`。MC に依存しない中核は `amaguri.lego.core`（`core/src/main/java`）。

## 1. 座標（レゴ格子）
- 横 X・Z: 1 ポッチ = 1 ブロック。ブロック座標と同じ整数。
- 縦 Y: **プレート単位 `y3`**。1 ブロック = 3 プレート。`y3 = blockY*3 + sub`（sub=0,1,2）。
- 部品が占めるマス: x..x+w-1, z..z+d-1, y3..y3+h-1（h: ブロック=3、プレート=1）。
- 部品の重なりは禁止。

## 2. 部品の種類 `PieceType`（id 文字列）
- ブロック `brick_AxB`、プレート `plate_AxB`。AxB は 1x1,1x2,1x3,1x4,1x6,1x8,2x2,2x3,2x4,2x6（計20種）。
- A = X 方向の長さ、B = Z 方向。
- **向き `rot` は 0〜3**（上から見て時計回りに 90°×rot）。部品の中の座標 (u,v)（u: 0..A-1、v: 0..B-1）→ 世界の (x,z)（部品の原点 x,z からの差）:
  rot0: (u, v) / rot1: (B-1-v, u) / rot2: (A-1-u, B-1-v) / rot3: (v, A-1-u)。足あとは rot が奇数なら B×A。
  左右対称な部品（ブロック・プレート）は rot2=rot0、rot3=rot1 と同じ形。設計図・世界の比較では同じものとみなす。
- **追加の形（8種、2026-12-20 追加）**。高さはどれもブロック（h=3）、ただし arch_1x6x2 は h=6。
  - `slope_Nx2`（N=1,2,4）: 幅 A=N、奥行き B=2。斜め面は v=0 の列（rot0 で −Z 側へ下る）。ポッチは v=1 の列の上面だけ。底は全面で接続。
  - `slope_inv_Nx2`（N=1,2,4）: 逆スロープ。下側が斜め（v=0 の列の下が欠ける）。底の接続は v=1 の列だけ。上面は全面ポッチ。
  - `arch_1x4`: A=1, B=4, h=3。底の接続は v=0 と v=3 だけ（中の 2 マスは下 2 段が空洞、上 1 段だけ）。上面は全面ポッチ。
  - `arch_1x6x2`: A=1, B=6, h=6。底の接続は v=0 と v=5 だけ。中は弧を描く空洞（どの段が空洞かは PieceType が持つ）。上面は全面ポッチ。
- **機能ブロック（4種、2026-12-20 追加）**: `fn_chest`・`fn_crafting_table`・`fn_furnace`（1x1、h=3、底は全面で接続、上面は全面ポッチ）、`fn_bed`（1x2、h=3、底は全面で接続、上面のポッチなし）。
  `PieceType.functional()` で並ぶ（`all()` の 28 種には入らない。`byId` では引ける）。`isFunctional()` が真。
  本物のブロック（`legobuild:lego_chest` 等）として置かれ、物理ではレゴ部品として構造に入る（描画は lego_cell ではなくそのブロック）。
  位置はブロック単位（y3 は 3 の倍数）。下がプレートの途中ならすき間になり接続しない。
- 各 PieceType は「占めるマス（重なり判定・当たり判定。空洞は占めない）」「底の接続マス」「上面のポッチのマス」を (u,v,段) で持つ。物理の接続 = 下の部品の上面ポッチのマス ∩ 上の部品の底の接続マス（世界座標で重なり、高さが合うもの）。
- 重さ `w` = 占めるマスの数（プレート単位）。ブロック・プレートは今までどおり A*B*h。

## 3. 色 `LegoColor`（id と RGB 固定）
white F4F4F4 / light_gray A0A5A9 / dark_gray 6C6E68 / black 1B2A34 / red C91A09 / dark_red 720E0F /
orange FE8A18 / yellow F2CD37 / gold D9A82E（金閣寺の金。明るめ）/ tan E4CD9E / brown 582A12（レディッシュブラウン）/
dark_brown 352100 / green 237841 / dark_green 184632 / blue 0055BF / light_blue 5A93DB / water 7DBFDD / sand_green A0BCAC
（18色。順番もこの通り。index 0..17）

## 4. 設計図ファイル（JSON, `format`:1）
```json
{"format":1,"id":"eiffel","name":"エッフェル塔","size":[X,Y3,Z],
 "pieces":[["brick_2x4","brown",x,y3,z,rot], ...]}
```
- 座標は設計図の原点（0,0,0）からの相対。y3=0 が地面（基礎板の上面）。
- **配列の順番がガイドの順番**（0 番から置く）。この順に 1 個ずつ置いたとき、途中で一度も崩れないこと（§5 で検査）。
- 置き場所: `src/main/resources/data/legobuild/blueprints/<id>.json`。

## 5. 崩れる判定（物理）— `amaguri.lego.core.Physics`
用語: 部品 P,Q の **接続（ジョイント）** = 上の部品の「底の接続マス」と下の部品の「上面のポッチのマス」が同じ高さで 1 マス以上重なる（§2）。重なったマスの集まりを「接続面」、マス数を n とする。横に並んだだけでは接続しない。
地面: `y3` 列の真下が地面のとき、その部品の底の接続マスは地面と接続する。地面には 2 種類ある:
- `CLUTCH`（レゴ基礎板）: ポッチでつながる。
- `REST`（ふつうの固いブロック）: 乗っているだけ（足場）。押し返すが引っぱれない。
強さ: 接続の耐える力 `cap = K × n`（`K = 30`）。`REST` は cap = 0。

判定（部品を置いた・消した後、関係する構造全体で行う）:
1. 構造に含まれる接続の高さ（`h` = 上の部品の底の y3）を全部挙げる。
2. 各 `h` について: 高さ `h` の接続だけを切った残りのつながりで成分に分ける（地面を 1 つの節点として含める）。地面を含まない成分は「浮いた塊」。高さ `h` の接続のうち両側が浮いた塊のものは、その塊どうしを 1 つにまとめる。
3. 浮いた塊ごとに: 支え = 地面側の成分へつながる高さ `h` の接続。重さ合計 W、重心 c（XZ、各部品の足あと中心を w で加重平均）。支えの接続面の全マスの角を含む凸包 H。距離 d = c と H の距離（中なら 0）。モーメント M = W×d。容量 C = 支えの cap 合計。
   - 支えが 0 本 → 落ちる。M > C + 1e-6 → 折れる。
4. 折れる塊が複数あれば `M/C`（C=0 なら無限大）が最大の塊を 1 つ落とす → その部品を全部消す → 1 からやり直し、崩れなくなるまで。
5. どの部品にも属さない「地面とまったくつながらない塊」も落ちる（2 の手順で自然に検出される）。

結果: 落ちた部品の一覧（落ちた順のグループ）。MOD はそれを「バラバラに飛び散る演出＋アイテムに戻る」で表す。

この規則の手触り: 支えの外へ素の部品が出られるのは約 4 ポッチまで。それより外は、接続の数と上の重さ次第で折れる。両側から支えた橋は落ちない。片側だけ先に伸ばすと折れる。

## 6. 中核 API（MC 非依存）
```java
amaguri.lego.core.PieceType   // byId(String), w(), d(), h(), weight(), all()
amaguri.lego.core.LegoColor   // enum、id(), rgb(), byId(String)
amaguri.lego.core.Piece       // record Piece(long id, PieceType type, LegoColor color, int x, int y3, int z, int rot) + sx() sz() 実寸
amaguri.lego.core.GroundQuery // interface { Ground at(int x, int y3, int z); } // その列の y3 の真下が地面か。Ground = NONE/CLUTCH/REST
amaguri.lego.core.Structure   // 部品集合。add/remove/occupied(x,y3,z)->Piece/近傍検索。
amaguri.lego.core.Physics     // static List<List<Piece>> settle(Structure s, GroundQuery g, Collection<Piece> touched)
amaguri.lego.core.Blueprint   // JSON 読み書き（依存ライブラリ無しの自前パーサ。Gson は使わない）
amaguri.lego.core.tools.Validate // main: 設計図を順に置いて崩れた最初の番号・重なり・統計(個数/種類/色)を出す
```
地面は `GroundQuery` で渡す（設計図の検査では y3==0 の全面を CLUTCH）。

## 7. MOD 側の担当と約束（26.2 Fabric）
フォルダ＝担当。自分のフォルダ・`lang_parts/<担当>/`・自分の gametest クラスだけ触る。担当間は `amaguri.lego.api.LegoApi` だけを通す（司令塔が管理）。
mixin が要るときは `<担当>/src/.../resources/legobuild_<担当>.mixins.json` を作り、fabric.mod.json の "mixins" に 1 行足す（ここだけ共有ファイルを触ってよい）。

| 担当 | フォルダ | 持ち物 |
|---|---|---|
| cell | cell/ | ブロック `legobuild:lego_cell`＋BlockEntity（CellRenderData を保存・同期・当たり判定）、`LegoApi.CELLS`、描画（チャンクに焼く）、部品アイテム 20 種と基礎板のモデル・テクスチャ |
| world | world/ | 部品アイテム 20 種（`legobuild:<type.id()>`）・基礎板ブロック `legobuild:baseplate`・クリエタブ、`LegoApi.PIECES/WORLD`、置く/壊す/物理（core.Physics）/崩れる演出、自由に置くときの置き場所の予告表示（client） |
| guide | guide/ | 設計図の読み込み・`/lego` コマンド・建設地（整地＋基礎板を自動で敷く）・ガイドの半透明表示・HUD・吸着（`LegoApi.GUIDE`）・進み具合 |
| press | press/ | レゴ加工機 `legobuild:lego_press`（ブロック→色の近いレゴ部品） |
| fn | fn/ | レゴ版の機能ブロック `legobuild:lego_chest` / `lego_crafting_table` / `lego_furnace` / `lego_bed` / `lego_door` / `lego_torch`（＋`lego_wall_torch`）、`LegoApi.FUNCTIONAL` |

機能ブロック（fn と world の約束）:
- チェスト・作業台・かまど・ベッドは置かれたら fn が `WORLD.addFunctional` で部品（fn_*）として登録する（サバイバルで置いたら paid）。ブロックが消えたら world が部品を消して物理を回す。
- 崩れたら world が `FUNCTIONAL.onCollapsed`（fn がブロックを消して中身をその場に散らす）を呼び、それが true（ブロックを実際に消した）で paid のものだけ `FUNCTIONAL.item` をアイテムとして出す。
- 機能ブロックが別の機能ブロックに置き換わったら、world は古い部品を消してから `FUNCTIONAL.onReplaced` を呼ぶ（fn が登録し直す）。チャンクを読んだ後の tick で、ブロックが無い機能ブロックの部品を world が消す。
- レゴのベッドの頭の側は村人の家（HOME の POI）になる（fn の mixin）。
- world は機能ブロックを地面（GroundQuery）に数えない・lego_cell に書かない・ガイドに知らせない（`piecesIn` にも含めない）。
- ドア・たいまつは構造に入れない（バニラどおり、支えが無くなると取れる）。
- レゴ加工機は本物（チェスト・作業台・かまど・各ベッド・各ドア・たいまつ）を `FUNCTIONAL.legoVersion` で 1:1 にレゴ版へ変える（単位の計算は通さない）。

共通の決まり:
- 画面の文字は日本語。en_us にも同じ日本語を入れる。
- 部品アイテムの色: データ部品 `legobuild:color`（LegoColor の id 文字列）を正とし、見た目の色付けのため `minecraft:dyed_color` も同じ RGB で付ける。名前は「2x4ブロック（茶）」「1x2プレート（金）」の形。色の日本語名: 白・明るい灰・暗い灰・黒・赤・暗い赤・オレンジ・黄・金・ベージュ・茶・こげ茶・緑・深緑・青・水色・水・くすみ緑（§3 の順）。
- 地面（GroundQuery）: 部品の底 y3 が 3 の倍数のとき、真下のブロック（blockY = y3/3 - 1）が baseplate → CLUTCH、lego_cell 以外で上面が固い（isFaceSturdy UP）→ REST、それ以外 NONE。
- 換算: レゴ加工機は ブロック 1 個 = 24 単位（単位 = 1 ポッチ × 1 プレート分。2x4 ブロック 1 個 = 24 単位）。設定で変えられる。
- 数値・見た目の判断に迷ったら、勝手に決めず「不確かな点」に書く。
