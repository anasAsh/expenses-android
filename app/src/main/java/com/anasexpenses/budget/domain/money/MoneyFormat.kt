package com.anasexpenses.budget.domain.money

import java.util.Locale

fun formatJodFromMilli(milli: Long): String =
    String.format(Locale.US, "%.3f", milli / 1000.0)

/** Read-only display form with thousands separators, e.g. `1,245.000`. Not for editable fields. */
fun formatJodDisplay(milli: Long): String =
    String.format(Locale.US, "%,.3f", milli / 1000.0)
