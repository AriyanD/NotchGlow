# پایداری سرویس‌ها در پس‌زمینه

## چه چیزی تغییر کرده؟
- وقتی «Enable notification rings» روشن است و هر دو دسترسی Notification access و Accessibility فعال‌اند، برنامه یک **Foreground Service** با اعلان دائمی و کم‌اهمیت اجرا می‌کند. این سرویس با بستن صفحهٔ برنامه از Recents متوقف نمی‌شود و در صورت کشته‌شدن فرایند، از Android درخواست راه‌اندازی مجدد می‌کند.
- پس از روشن‌شدن گوشی، بازشدن قفل اولیه یا به‌روزرسانی برنامه، گیرندهٔ بازیابی وضعیت دسترسی‌های سیستمی را بررسی می‌کند و در صورت نیاز Notification Listener را دوباره bind می‌کند.
- صفحهٔ راه‌اندازی، مسیر Battery optimization و صفحهٔ Auto-start سازندگان رایج را باز می‌کند.

## تنظیمات پیشنهادی دستگاه
1. **Battery:** برای NotchGlow حالت Unrestricted / No restrictions را انتخاب کنید. دکمهٔ «Unrestricted battery use» درخواست معافیت مستقیم از Doze را نمایش می‌دهد.
2. **Auto-start / background launch:** در Xiaomi / HyperOS، OPPO، Realme، vivo و Huawei اجازهٔ شروع خودکار و اجرای پس‌زمینه را روشن کنید.
3. **Recents:** در Xiaomi / HyperOS برنامه را در صفحهٔ برنامه‌های اخیر قفل کنید.
4. **Samsung:** برنامه را به فهرست Never sleeping apps اضافه کنید و مطمئن شوید در Sleeping apps یا Deep sleeping apps نیست.
5. **OPPO / Realme / vivo / Huawei:** گزینه‌های Auto-launch، Secondary launch و Run in background را در مدیریت شروع برنامه فعال کنید.

## محدودیت واقعی Android
- بستن Activity یا کنارزدن صفحه از Recents با **Force stop** از App info یا دکمهٔ Stop در Active apps اندروید 13 به بعد یکی نیست.
- Android عمداً بعد از Force stop، دریافت رویدادهای پس‌زمینه را تا اجرای دستی بعدی برنامه مسدود می‌کند. هیچ اپ معمولی نمی‌تواند این محدودیت را دور بزند.
- بعد از **Force stop**، اندروید دسترسی Accessibility برنامه را خاموش می‌کند. پس از بازکردن دوبارهٔ NotchGlow، اگر دسترسی فعال نبود، بنر بالای صفحه را انتخاب کنید یا از تنظیمات Accessibility آن را دوباره فعال کنید.
- بعضی رام‌های سازندگان حتی بعد از فعال‌بودن Foreground Service می‌توانند برنامه را محدود کنند؛ به همین دلیل تنظیمات باتری و Auto-start هنوز مهم‌اند.
- سرویس دائمی با خاموش‌کردن «Enable notification rings» متوقف می‌شود. اعلان آن کم‌اهمیت است و فقط وضعیت فعال‌بودن سرویس را نشان می‌دهد.

## بررسی روی گوشی
پس از نصب:
1. هر دو دسترسی Notification access و Accessibility را فعال کنید.
2. «Enable notification rings» را روشن نگه دارید و وجود اعلان «NotchGlow is active» را بررسی کنید.
3. برنامه را از Recents کنار بزنید؛ سپس با گوشی قفل‌شده یک اعلان آزمایشی بفرستید.
4. برای بررسی علت توقف:
~~~bash
adb logcat -s NotchGlow:*
adb shell dumpsys activity exit-info app.notchglow
adb shell dumpsys accessibility | grep -i -A3 notchglow
~~~
