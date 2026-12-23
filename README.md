# باتری‌یار | Battery Pro

اپلیکیشن بومی اندروید برای پایش وضعیت باتری؛ فارسی، راست‌چین، آفلاین و بدون تبلیغات.

## امکانات
- درصد شارژ و وضعیت شارژ/مصرف
- دما، ولتاژ، جریان و توان، در صورت ارائه توسط سخت‌افزار
- فناوری باتری، سلامت گزارش‌شده توسط اندروید و منبع اتصال
- برآورد زمان باقی‌مانده فقط در صورت وجود داده قابل اتکا
- نمودار سطح شارژ بر اساس نمونه‌های واقعی دریافت‌شده در زمان اجرای برنامه
- رابط تیره و واکنش‌گرا

## ساخت APK
با هر Push به شاخه main، GitHub Actions نسخه Debug را می‌سازد و در Artifact با نام `Battery-Pro-APK` قرار می‌دهد.

## حریم خصوصی
برنامه برای نمایش اطلاعات باتری به اینترنت، حساب کاربری یا سرور نیاز ندارد. اطلاعات از APIهای استاندارد اندروید خوانده می‌شود. بعضی مشخصات ممکن است در برخی مدل‌ها توسط سازنده ارائه نشوند.


## Version 1.2.0

- Custom Battery Pro launcher icon.
- Smart in-app charge target reminder (50–100%).
- Adjustable high-temperature warning threshold (35–50°C).
- Persian RTL interface with a dark, low-clutter dashboard.
- Live battery telemetry and charts remain local and offline.

**Important:** charge and temperature reminders are shown while the app is open. The app does not stop hardware charging. Battery current, power, capacity, and cycle data depend on what the Android device exposes; estimated values are labelled accordingly.
