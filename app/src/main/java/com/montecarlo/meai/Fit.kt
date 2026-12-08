package com.montecarlo.meai

/**
 * دقّة الإشعارات: قبل ما نرن، منقرأ العنوان والوصف مع بعض.
 * - تقنية مش تبعت Moe (Flutter، React Native، PHP...) حتى لو مخفية بالوصف: ما منرن
 * - مشروع ضخم (تطبيق سائق + عميل + لوحة تحكم، نسخة أوبر...) بميزانية تحت 500 دولار: ما منرن
 * - الإشعار بصوت بس للشغل اللي بالزبط تبع Moe (أندرويد، Kotlin، Google Play، تحويل موقع)
 */
object Fit {
    private val STACK_OFF = Regex(
        "flutter|فلاتر|فلتر|\\bdart\\b|react ?native|رياكت ?نيتف|\\bexpo\\b|laravel|لارافيل|\\bphp\\b|unity|يونيتي|يونتي|xamarin|\\.net maui|swift ?ui",
        RegexOption.IGNORE_CASE
    )
    private val BIG = listOf(
        "تطبيق (ال)?سائق|تطبيق (ال)?سائقين|driver app",
        "تطبيق (ال)?عميل|تطبيق (ال)?عملاء|تطبيق (ال)?ركاب|customer app|rider app",
        "لوحة (ال)?تحكم|داشبورد|admin panel|dashboard",
        "اوبر|أوبر|uber|bolt|بولت|كريم|careem|طلبات|talabat|clone|نسخة مطابقة|مطابق لتطبيق",
        "متعدد البائعين|multi.?vendor|marketplace|سوق إلكتروني|منصة متكاملة|نظام متكامل",
        "تتبع (ال)?رحلات|تتبع مباشر|live tracking|real.?time tracking|بث مباشر|غرف صوتية|live stream",
        "بوابة دفع|payment gateway|محفظة إلكترونية|wallet"
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    private val STRONG = Regex(
        "kotlin|كوتلن|كوتلين|android|أندرويد|اندرويد|google play|play store|play console|جوجل بلاي|قوقل بلاي|غوغل بلاي|متجر جوجل|متجر قوقل|webview|ويب فيو|تحويل (ال)?موقع|website to app|web to app|\\bapk\\b|\\baab\\b|رفع (ال)?تطبيق|نشر (ال)?تطبيق|publish (the |my |an )?app",
        RegexOption.IGNORE_CASE
    )

    /** أكبر رقم بالميزانية بالدولار (تقريبي) */
    fun budgetMax(budget: String): Double =
        Regex("[\\d][\\d,.]*").findAll(budget).mapNotNull { it.value.replace(",", "").toDoubleOrNull() }.maxOrNull() ?: 0.0

    /** سبب الرفض، أو null إذا المشروع مناسب يرن */
    fun reject(title: String, text: String = "", budget: String = ""): String? {
        val all = "$title ${text.take(2500)}"
        if (STACK_OFF.containsMatchIn(all)) return "stack"
        val bigHits = BIG.count { it.containsMatchIn(all) }
        val max = budgetMax(budget)
        if (bigHits >= 2 && (max == 0.0 || max < 500)) return "too big"
        return null
    }

    /** شغل Moe بالزبط: بيرن بصوت */
    fun strong(title: String, text: String = "") = STRONG.containsMatchIn("$title ${text.take(1500)}")
}
