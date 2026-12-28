package app.openpay.wallet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared-axis transition must reverse for every way back to a shallower page and move
 * forward when opening a tab or moving one level deeper.
 */
class NavigationTransitionTest {
    @Test
    fun openingFromWalletMovesForward() {
        assertTrue(navigationForward(AppDestination.Wallet, AppDestination.Add))
        assertTrue(navigationForward(AppDestination.Wallet, AppDestination.Security))
        assertTrue(navigationForward(AppDestination.Wallet, AppDestination.Detail("card-1")))
    }

    @Test
    fun returningToWalletMovesBackward() {
        assertFalse(navigationForward(AppDestination.Add, AppDestination.Wallet))
        assertFalse(navigationForward(AppDestination.Security, AppDestination.Wallet))
        assertFalse(navigationForward(AppDestination.Detail("card-1"), AppDestination.Wallet))
        assertFalse(navigationForward(AppDestination.Edit("card-1"), AppDestination.Wallet))
    }

    @Test
    fun addToDetailAndDetailToEditMoveForwardWhileReturningFromEditMovesBackward() {
        assertTrue(navigationForward(AppDestination.Add, AppDestination.Detail("card-1")))
        assertTrue(navigationForward(AppDestination.Detail("card-1"), AppDestination.Edit("card-1")))
        assertFalse(navigationForward(AppDestination.Edit("card-1"), AppDestination.Detail("card-1")))
    }
}
