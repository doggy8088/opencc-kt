# 變更記錄

## 0.1.7

第一個版本，移植自 opencc-rust 0.1.7。

- 內建 `cn`、`hk`、`tw`、`tw2`、`twp`、`jp` 的完整字典，建立轉換器時才讀取需要的部分。
- 支援 preset、自訂字典、字典群組，以及 XML-compatible HTML 的轉換與還原。
- 可用於 JVM 8 以上與 Android 7.0（API level 24）以上。

驗證與限制：

- 49 條 from/to 路線以全部字典與驗收語料比對，輸出與 opencc-rust 相同。
- 測試在 JDK 8、21、27 都通過。
- 以 AGP 9.0.1 建置 minSdk 24 並啟用 R8 的 App，在 Android 7.0 與 16 的模擬器上執行。49 條路線與 HTML 案例的結果都與 opencc-rust 相同。
- 還沒有在 Android 實體裝置上執行過。
- `HtmlConverter` 與 opencc-rust 的差異列在 `DEVELOPMENT.md`。
