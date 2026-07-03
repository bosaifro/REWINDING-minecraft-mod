# Rewinding

## English

Rewinding is a Fabric mod for Minecraft 26.2. It records recent block changes and saves world-state snapshots that can be restored from the mod screens.

Its purpose is to make recovery from unwanted world changes possible without commands or custom items.

Requirements: Minecraft 26.2, Fabric Loader 0.19.3 or newer, Fabric API, and Java 25 or newer.

Usage:

- Open the Quick Panel with `B` by default.
- Use Record State Now to save a snapshot.
- Use World States to restore, delete, or preview saved snapshots.
- Use Instant Undo from the Quick Panel or a configured shortcut to rewind recent recorded block changes.
- Use the Quick Panel settings to control recording, automatic saves, region scope, pre-death capture, and the instant-undo window.

Build:

```sh
./gradlew build
```

## العربية

الرجعى مود Fabric لماينكرافت 26.2. يسجّل تغييرات البلوكات الحديثة ويحفظ لقطات لحالة العالم يمكن استرجاعها من شاشات المود.

هدفه إتاحة الرجوع عن تغييرات العالم غير المطلوبة من دون أوامر أو عناصر مخصصة.

المتطلبات: Minecraft 26.2 وFabric Loader 0.19.3 أو أحدث وFabric API وJava 25 أو أحدث.

الاستخدام:

- افتح اللوحة السريعة بالمفتاح `B` افتراضياً.
- استخدم تسجيل الحالة الآن لحفظ لقطة.
- استخدم استعراض حالات العالم للاسترجاع أو الحذف أو معاينة اللقطات المحفوظة.
- استخدم التراجع اللحظي من اللوحة السريعة أو من اختصار تضبطه لاسترجاع تغييرات البلوكات الحديثة.
- تتحكم إعدادات اللوحة السريعة في التسجيل، والحفظ التلقائي، ونطاق الحفظ، والتقاط الحالة قبل الموت، ونافذة التراجع اللحظي.

البناء:

```sh
./gradlew build
```
