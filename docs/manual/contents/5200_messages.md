## <a id="appx-messages"></a>メッセージハンドラから取得できる情報

<a id="appx-ctip2-messages"></a>メッセージハンドラには<b>メッセージコード</b>(サーバー製品の説明書)により情報が渡されます
(CTIP 1.0 の処理情報は 4.0 で廃止)。

**情報**

| コード | 値 | 説明 |
| --- | --- | --- |
| 1001 |  | abort等により、正常に処理が中断された。 |
| 1801 | ページ番号(int) | 現在処理を開始したページ。 |
| 1802 | 見出し(string) | 現在出力した見出し。<span class="ioprop">output.pdf.bookmarks</span>か<span class="ioprop">processing.page-references</span>が有効なときだけ通知します(見出しの走査自体をその場合にしか行わないため)。 |
| 1803 | パス番号(int) | 現在処理を開始した処理のパス。 |
| <a id="appx-messages-annot"></a>1804 | 注釈(string) | 現在出力した注釈(cssj:annot属性で任意の要素に指定された注釈)。 |
| 1805 | タイトル(string) | ドキュメントのタイトル。 |
| 18FF | プラグイン名(string)<br />メッセージ(string) | プラグインからの情報メッセージ。 |
| 1806<span class="since">2.1.2</span> | ページの高さ(double) | pt単位のページの高さです。 <span class="ioprop">output.auto-height</span>がtrueのときだけ通知します。 |

**警告**

| コード | 値 | 説明 |
| --- | --- | --- |
| 2001 | リソースのURI(string) | ドキュメントから参照されたリソースURIの形式の不正。 |
| 2002 | ベースURI(string) | 文書のベースURIの形式の不正。 |
| 2801 | CSSファイルのURI(string) エラーメッセージ(string) | 形式が不正なCSSがあった。 |
| 2802 | CSSプロパティ名(string) | サポートされないCSSプロパティがあった。 |
| 2803 | CSSファイルのURI(string) | CSSファイルが存在しない。 |
| 2804 | プロパティ名(string) プロパティ値(string) | プロパティの値の形式が不正。 |
| 2805 | 処理命令名(string) 処理命令の値(string) | 不正な形式の処理命令があった。 |
| 2806 | CSSファイルのURI(string) 深さの限界値(string) | CSSの@importが深すぎる。 |
| 2807 | 参照元CSSのURI(string) 参照先CSSのURI(string) | CSSの@importがループしている。 |
| 2808 | HTML要素名(string) 属性名(string) 属性値(string) | HTMLの属性値の形式に不正がある。 |
| 280A | cssj:header属性の値(string) | cssj:header属性の値の形式に不正がある。 |
| 280B | リソースのURI(string) | リソースのURIの形式に不正がある。 |
| 280C | リンクのURI(string) | リンクのURIの形式に不正がある。 |
| 280D | SVGファイルのURI(string) エラーメッセージ(string) | SVGの形式に不正がある。 |
| 280E | XSLTファイルのURI(string) | XSLTファイルが存在しない。 |
| 280F |  | PIによる入出力プロパティの上書きが禁止されている。 |
| 2810 | 添付ファイルのURI(string) | PDFに添付しようとしたファイルが存在しない。 |
| 2811 | 画像ファイルのURI(string)<br />段階(string)<span class="since">4.0.0</span> | 画像を読み込めない。段階は<tt>resolve</tt>(参照を解決できない)・<tt>fetch</tt>(取得に失敗。HTTPの状態が分かるときは<tt>fetch: HTTP 404</tt>のように付ける)・<tt>decode</tt>(対応していない形式か壊れた画像)・<span class="since">4.0.0</span><tt>too-large 幅x高さ &gt; 上限</tt>(画素数が<span class="ioprop">input.image-pixel-limit</span>を超えるので展開しなかった)のいずれか。URIの認証情報は除いて出す。 |
| 2812 | PDFバージョン(string) 設定名(string) 設定値(string) | 現在のPDFバージョンで利用できない機能を使おうとした。 |
| 2813 | エラーメッセージ(string) | インラインオブジェクトの形式に不正がある。 |
| 2814 | リソースのURI(string) | リソースへのアクセスが許可されていない。 |
| 2816 | CSSプロパティ名(string) 値(string) エラーメッセージ(string) | CSSプロパティの値の形式に不正がある。 |
| 2817 | インラインスタイル(string) エラーメッセージ(string) | インラインCSSの形式に不正がある。 |
| 2818 | プロパティ名(string) | サポートされない入出力プロパティがある。 |
| 281C | プロパティ設定ファイルのURI(string) | プロパティ設定ファイルを読み込むことができない。 |
| 281D | 文字エンコーディング名(string) | サポートされない文字エンコーディング名を使おうとした。 |
| 281E | フォントファイルのURI(string) | フォントファイルを読み込むことができない。 |
| 281F | 対象のテキスト(string) | 使用可能なフォントがない。 |
| 28FF | プラグイン名(string)<br />メッセージ(string) | プラグインからの警告。 |
| 2820<span class="since">3.2.16</span> | 対象のテキスト(string) | 画像の絵文字は<span class="cssdecl">background-clip: text;</span>の切り抜きに使えない。 |
| 2821<span class="since">4.0.0</span> | プロパティ名(string) | 静的な組版に意味がないため意図的に無視するCSSプロパティ(<span class="cssprop">cursor</span>、<span class="cssprop">transition</span>、<span class="cssprop">animation-duration</span>等)。未対応(2802)とは区別される。 |
| 2822<span class="since">4.0.0</span> | プロパティ名(string)<br />出力形式(string)<br />近似の内容(string) | 対応しているが、その出力形式では厳密に描けず近似で描いた(透明を使えないPDF/A-1・PDF/X-1a・PDF/X-3(およびPDF 1.3以前)での<span class="cssprop">box-shadow</span>/<span class="cssprop">text-shadow</span>のぼかし——通常のPDFでは影を画素にして厳密に描きます<span class="since">4.0.0</span>——・SVGでの<span class="cssdecl">conic-gradient()</span>(PDFはメッシュシェーディングで厳密<span class="since">4.0.0</span>)・<span class="cssprop">mix-blend-mode</span>等)。PDFの<span class="cssprop">filter</span>は要素を画像にして厳密に描くが、その要素の文字が選択・検索できなくなるため、その旨をこの警告(内容 filter-rasterized)で知らせる<span class="since">4.0.0</span>。画像出力(PNG/JPEG)やSVG系出力では厳密に描けるものが多く、そのときは出ない。文書ごと・プロパティごとに1回。 |
| 2823<span class="since">4.0.0</span> | プロパティ名(string)<br />効かない理由(string) | 宣言は解釈できたが、その組み合わせでは効かない指定。浮動体・絶対配置の<span class="cssdecl">display: flex</span>/<span class="cssdecl">display: grid</span>は通常のブロックへ落ちる(itemは縦に積まれる)。未対応(2802)や意図的な無視(2821)と違い、<b>単体なら効くのに文脈のせいで落ちる</b>ものを知らせる。種類ごとに1回。 |
| 2824<span class="since">4.0.0</span> | 出力形式(string) | <span class="ioprop">output.image.transparent</span>が指定されたが、その出力形式は透明を保てないため背景を白のまま描いた。PNG・GIF・TIFFは保てる。JPEG・BMP・WBMPは保てない。文書ごとに1回。 |
| 2825<span class="since">4.0.0</span> | プロパティ名(string)<br />上限(string)<br />指定値(string) | 運用者の上限ファイル(<tt>jp.cssj.driver.limits</tt>)の値より緩い指定を受けた。指定は使わず、上限の値で変換する。 |
| 2826<span class="since">4.0.0</span> | 項目のパス(string) | 固定レイアウト(pre-paginated)のEPUBの項目に<tt>&lt;meta name="viewport"&gt;</tt>がない。既定の頁の大きさで組むので、頁の画像が何頁にも切れることがある。変換に1回だけ出る。 |
| 2827<span class="since">4.0.0</span> | 音声・動画のURI(string)<br />理由(string) | <tt>&lt;audio&gt;</tt>・<tt>&lt;video&gt;</tt>の音声・動画のファイルを読み込めない(参照を解決できない、取得に失敗した、アクセスが許可されていない)。要素の場所とポスターはそのまま組み、ページ分割SVGの頁のデータにはそのファイルを出さない。URIの認証情報は除いて出す。 |
| 2828<span class="since">4.0.0</span> | | 前方参照(<tt>target-counter()</tt>・<tt>target-counters()</tt>・<tt>target-text()</tt>)の頁番号や文字が、最後のパスの途中で変わった。目次の番号がずれている、または揺れているおそれがある。<span class="ioprop">processing.pass-count</span>を増やす。変換に1回だけ出る。 |
| 2829<span class="since">4.0.0</span> | 違った項目と頁数(string) | 1回組みで、EPUBの項目の頁数が<span class="ioprop">input.epub.page-counts</span>と違った(`3:28→29`はspineの3番目の項目が28頁でなく29頁だったこと。多いときは最初の5つ)。後ろの項目の頁番号は渡した数で数えたので、ずれている。`index.json`の`pageCount`で数を直して渡し直す。変換に1回だけ出る。 |
| 282A<span class="since">4.0.0</span> | プロパティ名(string)<br />除いたフィルタ(string) | 運用者の上限ファイル(<tt>jp.cssj.driver.limits</tt>)の<span class="ioprop">input.filters</span>に無い入力フィルタを指定された。そのフィルタは走らせない(文書が指定するXSLTで変換しないなど)。 |

**エラー**

| コード | 値 | 説明 |
| --- | --- | --- |
| 3001 | ドキュメントのURI(string) | メインドキュメントのURIの形式に不正がある。 |
| 3002 | エラーメッセージ(string) | 入出力エラー。 |
| 3801 | XSLTファイルのURI(string) | XSLTファイルの形式に不正がある。 |
| 3802 | 制限値(string) 設定値(double) | ページサイズの設定が制限を超えている。 |
| 3803 | エラーメッセージ(string) | XMLの形式に不正がある。 |
| 3804 | バイト数(long) | 出力ファイルの大きさが制限値を超えている。 |
| 3805 | 制限ページ数(int) | 出力ページ数が制限を超えている。 |
| 3806 | ドキュメントのURI(string) | サーバー側のメインドキュメントが存在しない。 |
| 3808 | XSLTファイルのURI(string) メッセージ(string) | XSLTプロセッサの警告メッセージ。 |
| 3809 | XSLTファイルのURI(string) メッセージ(string) | XSLTプロセッサのエラーメッセージ。 |
| 38FF | プラグイン名(string)<br />メッセージ(string) | プラグインからのエラー。 |
| 380D<span class="since">3.0.0</span> | エラーメッセージ(string) | ドキュメントの内容が空なのでページを生成できない。 |
| 380E<span class="since">4.0.0</span> | プロパティ名(string) 値(string) 理由(string) | PDF/Xの出力インテント指定が不正(ICCプロファイルを読めない・出力用でない・CMYKでない・識別名が空)。 |
| 380F<span class="since">4.0.0</span> | 要素名(string) 上限(int) 到達値(int) | 寸法が決まるまで中身を溜めておく要素(表・浮動体など)の内容が<span class="ioprop">processing.retained-text-limit</span>を超えた。変換は失敗する。 |
| 3810<span class="since">4.0.0</span> | ドキュメントのURI(string) 理由(string) | サーバー側のメインドキュメントの取得を許可していない(遠隔の利用者がサーバーの内側の宛先を指定したなど)。変換は失敗する。 |
| 3811<span class="since">4.0.0</span> | ドキュメントのURI(string) 理由(string) | サーバー側のメインドキュメントを取得できない(接続拒否・切断など)。変換は失敗する。 |
| 3812<span class="since">4.0.0</span> | 幅(string) 高さ(string) 上限(string) | 生成するラスター画像(画像出力の版面)の画素数が<span class="ioprop">output.image-pixel-limit</span>を超える。変換は失敗する。解像度か頁の大きさを下げる。 |
| 3813<span class="since">4.0.0</span> | 出力形式(string) | <span class="ioprop">output.type</span>に対応していない形式が指定された。 |
| 3814<span class="since">4.0.0</span> | PDFのバージョン(string) | PDF/UAを選んだのに、文書の言語が<span class="ioprop">output.pdf.tagged.lang</span>で指定されていない。 |
| 3815<span class="since">4.0.0</span> | 項目のパス(string)<br />XMLパーサのメッセージ(string) | EPUBの項目をXHTMLとして読めない。暗号化(DRM)されたEPUBか、項目が壊れている。 |
| 3816<span class="since">4.0.0</span> | 入力のURI(string)<br />ZIPの読み込みのメッセージ(string) | EPUBとして読めない。ZIP形式のファイルではない(名前だけ.epubの別の形式のファイルなど)。 |

**深刻なエラー**

| コード | 値 | 説明 |
| --- | --- | --- |
| 4001 | エラーメッセージ(string) | 予期しないエラー。 |
| 4801 | XSLTファイルのURI(string) メッセージ(string) | XSLTプロセッサの致命的エラーメッセージ。 |
| 48FF | プラグイン名(string)<br />メッセージ(string) | プラグインからの致命的エラー。 |

#### メッセージコードのフィルタリング

ドライバには全てのメッセージが送られます。
必要なメッセージだけを扱いたい場合は、**受け取り側で絞り込んでください**。
メッセージハンドラにはメッセージコードが渡されるので、
コードの範囲(例: 3000〜3FFFはエラー)で振り分けることができます。
実装方法は**開発マニュアル**(サーバー製品の説明書)の各言語の項を参照してください。
