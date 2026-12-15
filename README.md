# Cheki miLog

專為地下偶像推し活打造的原生 Android（Kotlin + Jetpack Compose + Room）拍立得紀錄與花費管理 App。

- **作者**：milo（Instagram: [@milo.160](https://www.instagram.com/milo.160/)）
- **最新 APK 下載**：前往本倉庫右側 **Releases** 頁面下載最新版 `Cheki_miLog_v*.apk`

## 主要功能
- 拍立得（Cheki）／自拍紀錄、互動月曆、成員／團體／「同一人」合併統計
- Z Fold 6 大螢幕自適應多欄成員檢視（小圖示／中圖示／詳細資料）與手動拖曳排序
- 即時花費計算（預設 HK\$70、成員個人專屬單價、單日獨立價覆蓋、月度預算與近 6 個月趨勢圖）
- 常用 LiveHouse / 場地自動記憶與當日快速沿用
- SNS 成果分享圖卡工作室（排行卡／九宮格／摘要報表）與 9 色應援主題／App 桌面圖示切換
- 本機一鍵備份與還原（`.zip` 含照片與設定 / `.csv` 報表 / 相容 Chekiroku `.chekiroku` 轉移）
- **GitHub 自動更新**：開啟 App 自動檢測 GitHub Releases 新版本並一鍵下載安裝

## 自動發佈流程
本專案已設定 `.github/workflows/release-apk.yml`：
每次更新 `app/build.gradle.kts` 的 `versionCode` / `versionName` 並推送至 `main` 分支後，GitHub Actions 會自動編譯、簽章並發佈新版 APK 至 GitHub Releases。
