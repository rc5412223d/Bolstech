# BolsTech｜無垠科技網路

**版本：0.1.0-alpha.14**
Minecraft Java **Fabric 26.3**｜Java 25

BolsTech 提供物品物流、能源網路與無線紅石設備。這個版本開始使用 Polymer Textured Blocks，讓未安裝 BolsTech 的原版客戶端也能看到專屬方塊外觀。

## alpha.12 程式碼檢查修正
- 修正發電機燃料與物品管道過濾器的手持物品互動入口。
- 物品管道搬運會檢查容器的可取出、可放入規則、堆疊上限，以及熔爐等側向容器開放的方向與欄位。
- 七種設備都有對應的方塊掉落表，破壞時會掉落自己的方塊物品，並遵守爆炸存活條件。
- 修正物品管道操作說明，避免要求潛行手持設定（該狀態會被 Minecraft 的一般互動流程略過）。

## 伺服器需求
- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1 或更新版本
- Fabric API 0.167.0+26.3 或相容版本
- Java 25
- BolsTech alpha.11 JAR

Polymer Bundled（Core、Textured Blocks、Resource Pack、AutoHost）會由 BolsTech JAR 內嵌載入，不需要玩家另外安裝模組。

## 讓伺服器自動傳送材質包
1. 將 BolsTech JAR 放入伺服器的 mods 資料夾，啟動伺服器一次後正常關閉。
2. 開啟 config/polymer/auto-host.json，將 enabled 設為 true，並保留 type 為 polymer:automatic。
3. 再次啟動伺服器。Polymer AutoHost 會生成並提供資源包。
4. 玩家第一次加入時，接受伺服器資源包提示。玩家不需要安裝 BolsTech 或 Polymer 客戶端模組。

若玩家拒絕必要的伺服器資源包，自訂方塊可能無法以預期外觀顯示。若設定檔不存在，請確認伺服器已成功載入內嵌的 Polymer AutoHost 模組。

## 設備
| 設備 | 功能 |
| --- | --- |
| 物品管道 | 在相連容器間搬運物品，可設定輸入、輸出與物品過濾 |
| 能源線 | 連接發電機、電池與科技燈 |
| 煤炭發電機 | 燃燒煤炭或木炭，每 tick 產生 12 EU |
| 能源電池 | 儲存上限 1,000,000 EU |
| 科技燈 | 消耗 1 EU/t，依能源狀態切換亮燈外觀 |
| 無線發射器 | 發送 main、alpha、beta、gamma 頻道訊號 |
| 無線接收器 | 接收相同頻道訊號並輸出紅石訊號 |

## 操作
- 物品管道：空手右鍵切換 AUTO → INPUT → OUTPUT。
- 物品管道：手持要過濾的物品直接右鍵設定；潛行空手右鍵清除過濾。
- 發電機：手持煤炭或木炭右鍵加入燃料；空手右鍵查看能源。
- 無線發射器：右鍵開關訊號；潛行右鍵切換頻道。
- 無線接收器：潛行右鍵切換頻道。

## 網路限制
- 物流網路最多掃描 128 個管道與 64 個相鄰容器。
- 能源網路最多掃描 256 條能源線。
- 超過上限時整次掃描暫停，不會以不完整網路資料進行部分傳輸。
- 物流採用冷卻與輪替目的地，能源消費者也採輪替分配。

## 材質與相容性
- 方塊使用 Polymer FULL_BLOCK 虛擬方塊狀態和 BolsTech 自訂 16×16 材質。
- 燈具分別使用關閉與點亮材質。
- 方塊物品使用 BolsTech 自訂物品模型；客戶端模型由伺服器資源包提供。
- 若 Polymer 自訂方塊狀態資源耗盡，程式會退回原版方塊外觀。

## 建置
使用 Java 25：Windows 執行 gradlew.bat build；Linux/macOS 執行 ./gradlew build。
輸出位置：build/libs/

## 測試狀態
alpha.11 會由 GitHub Actions 執行 Gradle 建置。CI 通過只代表程式可編譯及 JAR 可產生；仍需在專用伺服器上確認資源包生成、原版客戶端加入、方塊放置、互動、燈具切換及重新登入後的外觀。
