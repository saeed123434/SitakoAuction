<div dir="rtl">

# SitakoAuction 🇮🇷

> پلاگین آکشن‌هاوس (حراجی) حرفه‌ای و ضددوپ برای Paper 1.20.1 با خرید فوری، مزایده، پیش‌نمایش شالکر و ذخیره SQLite WAL

**نسخه:** `1.0.0` · **پلتفرم:** `Paper 1.20+` · **جاوا:** `17+` · **فایل‌های سورس:** `21 اصلی / 2 تست`

---

## نحوه کارکرد پلاگین

یک بازار آنلاین متصل به Vault با دستور `/ah` و دیتابیس ایمن SQLite WAL فراهم می‌کند. بازیکنان می‌توانند آیتم‌ها را برای خرید فوری یا مزایده زمان‌دار ثبت کنند، محتویات شالکر باکس را پیش از خرید داخل منو ببینند و آیتم‌های خریداری‌شده یا منقضی‌شده را با خیال راحت و بدون باگ دوپ از Claim Box تحویل بگیرند.

## ویژگی‌های کلیدی

- پشتیبانی از خرید فوری (Buy-It-Now) و مزایده زمان‌دار (Bid Auctions) متصل به Vault.
- پیش‌نمایش کامل محتویات شالکر باکس قبل از خرید.
- صندوق تحویل امن (Claim Box) و تراکنش‌های SQLite WAL کاملاً ضددوپ.
- دسته‌بندی، جستجو، مرتب‌سازی و مدیریت آگهی‌های شخصی.

## دستورات (Commands)

| دستور | نحوه استفاده | توضیح |
| :--- | :--- | :--- |
| `/ah` | `/ah [sell|browse|buy|search|claim|expired|my|bids|history|admin|reload]` | Open the Sitako Auction House or sell/browse/claim items |

## دسترسی‌ها (Permissions)

| نود دسترسی | پیش‌فرض | توضیح |
| :--- | :---: | :--- |
| `sitakoauction.use` | `true` | Browse and buy items on the Auction House |
| `sitakoauction.sell` | `true` | List items for sale on the Auction House |
| `sitakoauction.bid` | `true` | Place bids on bid auctions |
| `sitakoauction.limit.unlimited` | `op` | Unlimited active auction listings |
| `sitakoauction.admin` | `op` | View global auction logs, force-cancel listings, and reload SitakoAuction |

## تنظیمات و پیش‌نیازها

- دیتابیس سبک و سریع **SQLite** (حالت WAL)
- اتصال به **Vault API**
- ادغام‌های اختیاری: `Vault`، `SitakoEssentials`، `SitakoRanks`
- بخش‌های `config.yml`: `prefix`، `economy`، `durations`، `limits`، `broadcasts`، `blacklisted-materials`

## بیلد و نصب (Build & Install)

</div>

```bash
mvn clean package
```

<div dir="rtl">

1. فایل `.jar` ساخته‌شده را از پوشه `target/` به پوشه `plugins/` سرور خود منتقل کنید.
2. سرور را ری‌استارت کنید تا فایل‌های تنظیمات پیش‌فرض ساخته شوند.

---

ساخته‌شده با ❤️ توسط **saeed1234** 🇮🇷 — توسعه‌دهنده پلاگین‌های اختصاصی ماینکرفت (**TakoMC / Sitako**)

</div>
