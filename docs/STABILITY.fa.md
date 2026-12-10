# پایداری سرویس‌ها روی شیائومی / HyperOS

## چرا گاهی قطع می‌شود یا دسترسی Accessibility از اول خواسته می‌شود؟
1. **کلید امضای متفاوت در هر بیلد.** اگر `app/debug.keystore` در مخزن نباشد، CI برای هر بار اجرا یک کلید تصادفی می‌سازد. APK جدید روی قبلی نصب نمی‌شود و اندروید ممکن است همه‌ی دسترسی‌ها را فراموش کند. راه‌حل: workflow به نام **Generate stable signing key** را یک بار اجرا کنید، فایل `debug.keystore` را از Artifacts بگیرید و داخل پوشه‌ی `app/` مخزن آپلود کنید.
2. **Swipe کردن برنامه در Recents.** در شیائومی این کار می‌تواند برنامه را force-stop کند و اندروید سرویس Accessibility آن را از لیست فعال‌ها حذف کند. برنامه را در Recents **قفل** کنید، Autostart را روشن و Battery را روی «No restrictions» بگذارید.
3. **بازیابی خودکار (اختیاری).** یک بار با adb این دستور را بزنید تا برنامه بتواند بعد از راه‌اندازی دوباره سرویس خودش را روشن کند:
```bash
adb shell pm grant app.notchglow android.permission.WRITE_SECURE_SETTINGS
```
در شیائومی ممکن است لازم باشد «USB debugging (Security settings)» هم روشن باشد.

## تشخیص علت واقعی
```bash
adb logcat -s NotchGlow:*
adb shell dumpsys activity exit-info app.notchglow
adb shell dumpsys accessibility | grep -i -A3 notchglow
```
