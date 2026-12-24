package no1.payamax.utils

import no1.payamax.utils.calendar.PersianCalendar
import java.util.Calendar
import java.util.Locale


fun String.isValidPhone(): Boolean {
    return this.startsWith("0")
}

fun String.isValidMobile(): Boolean {
    return this.startsWith("09") && this.length == 11
}

private fun String.dateFormatFromShamsi(getStringArray: (Int) -> Array<String>): String {//input is persian DateTime i.e: "1397-08-20T09:30:01Z"

    val indexOfT = indexOf("T")
    val date = substring(0, indexOfT)

    val weekDayName = date.dayOfWeek(getStringArray)

    //val tmp = PersianCalendarUtils.getTodayOrTomorrowOrAfterTomorrowString(date)

    return "$weekDayName، ${date.replace("-", "/")}"
}

private fun String.dateTimeFormatFromShamsi(getStringArray: (Int) -> Array<String>): String {//input is persian DateTime i.e: "1397-08-20T09:30:01Z"
    val indexOfT = indexOf("T")
    val date = substring(0, indexOfT)
    val weekDayName = date.dayOfWeek(getStringArray)
    val time = substring(indexOfT + 1)
    val lastIndexOfColon = time.lastIndexOf(":")

    //val tmp = PersianCalendarUtils.getTodayOrTomorrowOrAfterTomorrowString(date)

    return "$weekDayName، ${date.replace("-", "/")} ساعت: ${time.substring(0, lastIndexOfColon)}"

}

fun String.toPersianDateTimeString(getStringArray: (Int) -> Array<String>): String {//input format: 2018-11-03T14:19:10Z
    if (startsWith("2")) {//miladi
        val indexOfT = indexOf("T")
        var date = substring(0, indexOfT).replace("/", "-")

        val (gYear, gMonth, gDay) = getDateTripleFromDateString(date)

        val hPc = PersianCalendar()
        hPc.gregorianToPersian(gYear, gMonth, gDay)


        val pYear = hPc.getYear()
        val pMonth = hPc.getMonth()
        val pDay = hPc.getDay()

        date = String.format(Locale.ENGLISH, "%04d", pYear) + "/" +
                String.format(Locale.ENGLISH, "%02d", pMonth + 1) + "/" +
                String.format(Locale.ENGLISH, "%02d", pDay)

        val weekDayName = date.dayOfWeek(getStringArray)
        //val tmp = PersianCalendarUtils.getTodayOrTomorrowOrAfterTomorrowString(date)

        val time = substring(indexOfT + 1)
        val lastIndexOfColon = time.lastIndexOf(":")

        return "$weekDayName، ${date.replace("-", "/")} ساعت: ${
            time.substring(
                0,
                lastIndexOfColon
            )
        }"

    } else {//shamsi
        return dateTimeFormatFromShamsi(getStringArray)
    }
}

fun String.dayOfWeek(getStringArray: (Int) -> Array<String>): String {
    val millis = toMillis()
    return millis.dayOfWeek(getStringArray)
}

fun String.toMillis(): Long {
    if (startsWith("2")) {//miladi: 2018-11-03T14:19:10Z
        val indexOfT = indexOf("T")
        if (indexOfT != -1) {
            val date = substring(0, indexOfT).replace("/", "-")

            val (gYear, gMonth, gDay) = getDateTripleFromDateString(date)

            val time = substring(indexOfT + 1)

            val (hour, minute) = getTimePairFromString(time)

            val instance = getGregorianCalendar(gYear, gMonth, gDay, hour, minute)

            return instance.timeInMillis
        } else {////miladi: 2018-11-03
            val date = this.replace("/", "-")
            val (gYear, gMonth, gDay) = getDateTripleFromDateString(date)

            val instance = getGregorianCalendar(gYear, gMonth, gDay, 0, 0)

            return instance.timeInMillis
        }

    } else {//shamsi: 1397-08-09T09:30:01Z
        val indexOfT = indexOf("T")
        if (indexOfT != -1) {
            val date = substring(0, indexOfT).replace("/", "-")
            val (pYear, pMonth, pDay) = getDateTripleFromDateString(date)

            val hPc = PersianCalendar()
            hPc.persianToGregorian(pYear, pMonth, pDay)

            val gYear = hPc.getYear()
            val gMonth = hPc.getMonth()
            val gDay = hPc.getDay()


            val time = substring(indexOfT + 1)

            val (hour, minute) = getTimePairFromString(time)

            val instance = getGregorianCalendar(gYear, gMonth, gDay, hour, minute)

            return instance.timeInMillis
        } else {//shamsi: 1397-08-09
            val date = this.replace("/", "-")
            val (pYear, pMonth, pDay) = getDateTripleFromDateString(date)

            val hPc = PersianCalendar()
            hPc.persianToGregorian(pYear, pMonth, pDay)

            val gYear = hPc.getYear()
            val gMonth = hPc.getMonth()
            val gDay = hPc.getDay()

            val instance = getGregorianCalendar(gYear, gMonth, gDay, 0, 0)

            return instance.timeInMillis
        }

    }

}

private fun getTimePairFromString(time: String): Pair<Int, Int> {
    val hour = Integer.parseInt(time.split(":")[0])
    val minute = Integer.parseInt(time.split(":")[1])
    return Pair(hour, minute)
}

//returns zero based month
private fun getDateTripleFromDateString(date: String): Triple<Int, Int, Int> {
    val year = Integer.parseInt(date.split("-")[0])
    val month = Integer.parseInt(date.split("-")[1]) - 1
    val day = Integer.parseInt(date.split("-")[2])
    return Triple(year, month, day)
}

private fun getGregorianCalendar(
    gYear: Int,
    gMonth: Int,
    gDay: Int,
    hour: Int,
    minute: Int
): Calendar {
    val instance = Calendar.getInstance()
    instance.set(Calendar.YEAR, gYear)
    instance.set(Calendar.MONTH, gMonth)
    instance.set(Calendar.DAY_OF_MONTH, gDay)
    instance.set(Calendar.HOUR_OF_DAY, hour)
    instance.set(Calendar.MINUTE, minute)
    instance.set(Calendar.SECOND, 0)
    instance.set(Calendar.MILLISECOND, 0)
    return instance
}


/** Persian digits when the app is in Persian, unchanged otherwise. */
fun String.localizedDigits(language: AppLanguage): String = when (language) {
	AppLanguage.PERSIAN -> toPersianDigits()
	AppLanguage.ENGLISH -> this
}

/** Persian (۰–۹) and Arabic (٠–٩) digits turned into English ones, as phone numbers are stored. */
fun String.toEnglishDigits(): String = buildString(length) {
	for (c in this@toEnglishDigits) {
		append(
			when (c) {
				in '۰'..'۹' -> '0' + (c - '۰')
				in '٠'..'٩' -> '0' + (c - '٠')
				else -> c
			}
		)
	}
}

/** The Arabic ي and ك turned into the Persian ی and ک, so both spellings match in searches. */
fun String.toPersianLetters(): String = replace('ي', 'ی').replace('ك', 'ک')

/**
 * Text as it is stored and searched in `PayamakEntity.queryable`: Persian letters for ي and ك,
 * and spaces for zero-width non-joiners.
 */
fun String.toQueryable(): String = toPersianLetters().replace('\u200C', ' ')

/**
 * [this] wrapped in a Unicode isolate whose direction follows its first letter: right to left for
 * Persian, Arabic or Hebrew, left to right otherwise. So "yeah!" stays "yeah!" in a Persian layout.
 */
fun String.isolatedByFirstLetter(): String {
	val first = firstOrNull { it.isLetter() }
	val rtl = first != null && Character.getDirectionality(first).let {
		it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
	}
	return (if (rtl) "\u2067" else "\u2066") + this + "\u2069"
}

fun String.toPersianDigits(): String {
	val englishDigits = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9')
	val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
	var result = this
	for (i in 0..9) {
		result = result.replace(englishDigits[i], persianDigits[i])
	}
	return result
}


fun String?.isUsable(): Boolean {
	return !isNullOrBlank()
}