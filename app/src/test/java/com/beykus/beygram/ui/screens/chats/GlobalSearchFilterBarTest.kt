package com.beykus.beygram.ui.screens.chats

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Message filters must not look active in the chats and people categories, where they do not apply. */
class GlobalSearchFilterBarTest {
    @Test fun filtersBelongToTheMessageCategories() {
        assertTrue(searchFiltersApplyTo(GlobalSearchCategory.All))
        assertTrue(searchFiltersApplyTo(GlobalSearchCategory.Messages))
        assertTrue(searchFiltersApplyTo(GlobalSearchCategory.Media))
    }

    @Test fun chatAndPeopleCategoriesHideMessageFilters() {
        assertFalse(searchFiltersApplyTo(GlobalSearchCategory.Chats))
        assertFalse(searchFiltersApplyTo(GlobalSearchCategory.People))
    }
}
