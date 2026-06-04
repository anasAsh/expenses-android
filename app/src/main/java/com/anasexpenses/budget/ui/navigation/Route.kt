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
    data object Accounts : Route("accounts")

    /** Transactions list filtered to one account (across the visible cycle). */
    data object TransactionsForAccount : Route("transactions/account/{accountId}") {
        fun routeWithArgs(accountId: Long) = "transactions/account/$accountId"
    }
    data object Settings : Route("settings")
    data object TransactionEdit : Route("transactionEdit/{id}") {
        fun routeWithArgs(id: Long) = "transactionEdit/$id"
    }

    data object CategoryEdit : Route("categoryEdit/{categoryId}") {
        fun routeWithArgs(categoryId: Long) = "categoryEdit/$categoryId"
    }

    /** Edit (or create when id <= 0) an account. */
    data object AccountEdit : Route("accountEdit/{accountId}") {
        fun routeWithArgs(accountId: Long) = "accountEdit/$accountId"
    }
}
