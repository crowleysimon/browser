package com.crowleysimon.browser.ui.screens.address

import javax.inject.Inject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the C2 regression: a screen ViewModel without @HiltViewModel cannot
 * be constructed by hiltViewModel() and crashes at runtime — only visible on
 * device. @HiltViewModel has CLASS retention (invisible to reflection), so
 * pin the annotation at the bytecode level; the @Inject constructor IS
 * runtime-visible.
 */
class ViewModelWiringTest {
    @Test
    fun addressViewModel_isAHiltViewModel() {
        val bytes = AddressViewModel::class.java
            .getResourceAsStream(
                "/com/crowleysimon/browser/ui/screens/address/AddressViewModel.class",
            )
            ?.use { it.readBytes() }
        assertTrue("class file must exist", bytes != null)
        val pool = String(bytes!!, Charsets.ISO_8859_1)
        assertTrue("AddressViewModel must be @HiltViewModel", pool.contains("HiltViewModel"))
        val injectable = AddressViewModel::class.java.declaredConstructors.any {
            it.isAnnotationPresent(Inject::class.java)
        }
        assertTrue("AddressViewModel needs an @Inject constructor", injectable)
    }
}
