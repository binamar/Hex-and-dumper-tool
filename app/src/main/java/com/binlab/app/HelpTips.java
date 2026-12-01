package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;

/** Arabic help: long-press any toolbar button for an explanation; tap the file info line for the full guide. */
public final class HelpTips {

    private HelpTips() {}

    private static void tip(final Activity a, Button b, final String title, final String text) {
        if (b == null) return;
        b.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                new AlertDialog.Builder(a).setTitle(title).setMessage(text)
                        .setPositiveButton("حسنًا", null).show();
                return true;
            }
        });
    }

    public static void attach(final Activity a, MainUiLayout ui) {
        tip(a, ui.openButton, "Open - فتح ملف",
                "يفتح أي ملف من هاتفك. التطبيق ينسخه إلى مساحة مؤقتة ويعمل على النسخة، فالملف الأصلي لا يتغير أبدًا.");
        tip(a, ui.saveButton, "Save - حفظ",
                "يحفظ تعديلاتك في ملف جديد تختار اسمه ومكانه. بعدها استبدل الملف القديم بالجديد يدويًا في اللعبة.");
        tip(a, ui.goToButton, "Go To - انتقال",
                "تكتب عنوانًا (Offset) بالهكس مثل 1A40 فيقفز إليه مباشرة.");
        tip(a, ui.searchButton, "Search - بحث",
                "ثلاثة أنواع:\nHEX: بايتات مثل 4D 5A، ويمكن استخدام ?? لأي بايت مجهول (4D ?? 5A).\nTEXT: نص حسب الجدول النشط.\nNUMBER: رقم عشري يُبحث عنه بأحجام 16/32/64 بت.\nFind Next يذهب للنتيجة التالية، وFind All يعرض كل النتائج.");
        tip(a, ui.nextButton, "Next - التالي",
                "ينتقل إلى النتيجة التالية للبحث الأخير.");
        tip(a, ui.undoButton, "Undo - تراجع",
                "يتراجع عن آخر تعديل أجريته. الرقم بين القوسين هو عدد التعديلات التي يمكن التراجع عنها.");
        tip(a, ui.historyButton, "History - سجل التعديلات",
                "يعرض كل تعديل (العنوان، القيمة القديمة، الجديدة). اضغط تعديلًا للانتقال إليه أو للتراجع عنه. يمكنك تصدير التعديلات كملف JSON واستيرادها على نسخة أخرى من الملف.");
        tip(a, ui.elfButton, "ELF/ARM64",
                "لملفات .so مثل libil2cpp.so. يحوّل عنوان الذاكرة (RVA) إلى موضع الملف الحقيقي، ويعرض رموز الدوال، ويعطيك قوالب تعديل جاهزة (إرجاع true أو false أو رقم ثابت).");
        tip(a, ui.metadataButton, "Metadata",
                "لملف global-metadata.dat فقط. يعرض أسماء الكلاسات والحقول والدوال في ألعاب Unity (مثل Coin و Wallet). لا يعمل مع الملفات الأخرى.");
        tip(a, ui.bundleButton, "UnityFS",
                "لملفات .bundle من ألعاب Unity. يعرض الملفات التي بداخلها ويستخرج أيًا منها.");
        tip(a, ui.diffButton, "Diff - مقارنة",
                "يقارن ملفين (الأصلي والمعدّل) ويعرض مواضع الاختلاف. مفيد لمعرفة مكان تغيّر الرصيد بين حفظين للعبة.");
        tip(a, ui.stringsButton, "Strings - النصوص",
                "يستخرج النصوص المقروءة من أي ملف باينري مع عنوان كل نص، ويمكنك البحث فيها وتصديرها.");
        tip(a, ui.bookmarkAddButton, "Bookmark - إشارة",
                "يحفظ الموضع الحالي باسم من اختيارك لتعود إليه لاحقًا.");
        tip(a, ui.bookmarksButton, "Bookmarks - الإشارات",
                "قائمة المواضع المحفوظة. اضغط موضعًا للانتقال إليه.");
        tip(a, ui.tableButton, "Table - جدول الحروف",
                "يجعل العمود الأيمن يعرض النص بحسب جدولك. يمكنك استيراد ملف .tbl جاهز، أو اختيار جدول جاهز، أو إضافة حرف يدويًا (القيمة 2D = الحرف H مثلًا). كل سطر يمكن تعطيله أو تفعيله بدون حذفه.");
        tip(a, ui.relSearchButton, "RelSearch - بحث نسبي",
                "لفك ترميز مجهول: اكتب كلمة تعرف أنها في اللعبة (مثل COIN). يبحث عن بايتات تتبع نفس نمط الفروق بين الحروف، ثم يبني جدولًا منها.");
        tip(a, ui.inspectButton, "Inspect - مفتش القيم",
                "حدد من 1 إلى 8 بايتات فيعرضها كأرقام (8/16/32/64 بت) وعشري ونص، بالترتيبين Little و Big.");
        tip(a, ui.scriptButton, "Script - محرر النص",
                "للترجمة: يستخرج النصوص بحسب الجدول النشط. اضغط سطرًا واكتب ترجمتك، والتطبيق يحوّلها إلى بايتات ويمنعك من تجاوز الطول الأصلي. يدعم CSV والوسوم والقاموس.");
        tip(a, ui.romToolsButton, "ROM Tools - أدوات الروم",
                "للألعاب القديمة: بحث عن المؤشرات (Pointers) وتحديثها، مساحة فارغة لنص أطول، عارض صور التايلات والخط، إصلاح الـchecksum، وتصدير أو تطبيق باتش IPS.");

        ui.fileInfoText.setOnClickListener(v -> showGuide(a));
        ui.emptyText.setText(ui.emptyText.getText()
                + "\n\nاضغط مطولًا على أي زر في الشريط العلوي لشرحه بالعربية."
                + "\nاضغط على سطر معلومات الملف لعرض الدليل السريع.");
    }

    public static void showGuide(Activity a) {
        String g = "تعديل رقم في ملف حفظ:\n"
                + "1) Open وافتح ملف الحفظ.\n"
                + "2) Search ثم NUMBER واكتب رقمك الحالي (مثل 1234).\n"
                + "3) اضغط على البايت لتعديله، ثم Save كملف جديد.\n\n"
                + "ترجمة لعبة قديمة (روم):\n"
                + "1) Open وافتح الروم.\n"
                + "2) Table ثم اختر جدولًا جاهزًا أو استورد ملف .tbl الخاص باللعبة.\n"
                + "3) Script لاستخراج النصوص وكتابة الترجمة.\n"
                + "4) إن طالت الجملة: ROM Tools لإيجاد مساحة فارغة وتحديث المؤشرات.\n"
                + "5) Save كملف جديد، أو صدّر الفرق كباتش IPS.\n\n"
                + "ألعاب Unity:\n"
                + "Metadata لملف global-metadata.dat، وELF/ARM64 لملف libil2cpp.so، وUnityFS لملفات .bundle.\n\n"
                + "ملاحظة: الملف الأصلي لا يتغير أبدًا. كل التعديلات تُحفظ في نسخة جديدة.";
        new AlertDialog.Builder(a).setTitle("دليل سريع").setMessage(g)
                .setPositiveButton("حسنًا", null).show();
    }
}
