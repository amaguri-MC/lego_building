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
- A = X 方向の長さ、B = Z 方向。`rot`=0 はそのまま、`rot`=1 は 90° 回して A と B を入れ替える。
- 重さ `w = A*B*h`（ブロック 3・プレート 1 を掛ける）。

## 3. 色 `LegoColor`（id と RGB 固定）
white F4F4F4 / light_gray A0A5A9 / dark_gray 6C6E68 / black 1B2A34 / red C91A09 / dark_red 720E0F /
orange FE8A18 / yellow F2CD37 / gold BB9A4F（パールゴールド）/ tan E4CD9E / brown 582A12（レディッシュブラウン）/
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
用語: 部品 P,Q の **接続（ジョイント）** = 上の部品の底面の高さ == 下の部品の上面の高さ、かつ XZ の足あとが 1 マス以上重なる。重なった長方形を「接続面」、マス数を n とする。横に並んだだけでは接続しない。
地面: `y3` 列の真下が地面のとき、その部品の底のマスは地面と接続する。地面には 2 種類ある:
- `CLUTCH`（レゴ基礎板）: ポッチでつながる。
- `REST`（ふつうの固いブロック）: 乗っているだけ（足場）。押し返すが引っぱれない。
強さ: 接続の耐える力 `cap = K × n`（`K = 30`）。`REST` は cap = 0。

判定（部品を置いた・消した後、関係する構造全体で行う）:
1. 構造に含まれる接続の高さ（`h` = 上の部品の底の y3）を全部挙げる。
2. 各 `h` について: 高さ `h` の接続だけを切った残りのつながりで成分に分ける（地面を 1 つの節点として含める）。地面を含まない成分は「浮いた塊」。高さ `h` の接続のうち両側が浮いた塊のものは、その塊どうしを 1 つにまとめる。
3. 浮いた塊ごとに: 支え = 地面側の成分へつながる高さ `h` の接続。重さ合計 W、重心 c（XZ、各部品の足あと中心を w で加重平均）。支えの接続面すべての角を含む凸包 H。距離 d = c と H の距離（中なら 0）。モーメント M = W×d。容量 C = 支えの cap 合計。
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
