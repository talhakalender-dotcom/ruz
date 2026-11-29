# Ruz

*Rûz*: gün. Google Görevler tarzında tek sayfalık bir görev uygulaması, yanında **Gantt şeması**.
Android uygulaması (Galaxy Z Fold 7 için tasarlandı), Kotlin Multiplatform ile yazıldı.

**Tarayıcıda dene:** https://talhakalender-dotcom.github.io/ruz/ (örnek verilerle; sayfa yenilenince başa döner, mikrofon ve bildirim yok)

## Ne yapıyor

- **Sekmeler:** GANTT, Hızlı notlar, kendi listelerin (Yapılacaklar, Notlar, Takip…), + Yeni liste.
- **Listeler:** alt görevler (tek kademe), üst görevi kapatınca tek satır ve "n görev", basılı tutup sürükleyerek sıralama,
  sağa çekince alt görev / sola çekince üst seviye, Tamamlananlar bölümü, Benim sıram / Tarih sıralaması.
- **Görev detayı:** liste değiştirme, ayrıntı, son tarih, tarih/saat, tekrar, hatırlatıcı, alt görevler, bağlar.
- **Gantt:** tarihi olan görevler; tarih/saat çubuğun başı, son tarih sonu (yalnız son tarih: ◆). Liste → üst görev → alt görev
  gruplu; yakınlaştırma, basılı tutup taşıma, uçtan çekme, üstüne bırakınca bağlama (ardıllar birlikte kayar), tekrarlar soluk.
- **Widget:** geciken, bugünkü ve yakındaki görevler; 🎤 ile söylediğin doğrudan Hızlı notlara düşer, + yeni görev.
- **Hatırlatıcı:** tarihli görevde bildirim ("Bitti", "10 dk ertele").

## Yapı

- `core/`: arayüzden bağımsız saf mantık (görev tarihlerinin Gantt karşılığı, sürükle-girintile kuralı, tekrar, zamanlama motoru). Testleri JVM'de ve Node.js'te koşar.
- `shared/`: ortak kod. Veri (SQLDelight, `TaskRepository`), arayüz (Compose Multiplatform). Android'e özel kısımlar `androidMain` içinde (veritabanı sürücüsü, hatırlatıcılar, konuşma tanıma).
- `androidApp/`: Android kabuğu (Activity, widget, sesli Hızlı not, simge, imza).
- `webApp/`: tarayıcı deneme sürümü (Kotlin/Wasm), bellekte örnek verilerle çalışır.

## Derleme

Her push'ta GitHub Actions testleri çalıştırır ve APK'yı derler. `main` dalında APK **Releases → son** altına, web sürümü GitHub Pages'e konur.
Diğer dallarda APK, Actions çalıştırmasının "Artifacts" bölümünden indirilir.

İmza için repo'nun gizli ayarlarında `RUZ_KEYSTORE_B64` ve `RUZ_KEYSTORE_PASSWORD` tanımlı olmalı.
Anahtar dosyası repoda durmaz; yedeği ayrıca saklanır.
