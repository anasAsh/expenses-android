package com.anasexpenses.budget.ui.navigation

sealed class Route(val route: String) {
    data object Home : Route("home")
    data object Transactions : Route("transactions")

    /** Transactions list pre-filtered to needs-review entries. */
    data object TransactionsNeedsReview : Route("transactions/needs")

    /** Transactions list filtered to one category (same month as global selection). */
    data object TransactionsForCategory : Route("transactions/category/{categoryId}") {
        fun routeWithArgs(categoryId: Long) = "transactions/category/$categoryId"
    }
    data object Categories : Route("categories")
    data object Settings : Route("settings")
    data object TransactionEdit : Route("transactionEdit/{id}") {
        fun routeWithArgs(id: Long) = "transactionEdit/$id"
    }

    data object CategoryEdit : Route("categoryEdit/{categoryId}") {
        fun routeWithArgs(categoryId: Long) = "categoryEdit/$categoryId"
    }
}
