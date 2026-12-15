package io.nekohasekai.sagernet.ui.profile

import androidx.preference.PreferenceFragmentCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.outbound.types.Sstp
import io.nekohasekai.sagernet.ui.ValidationForm
import io.nekohasekai.sagernet.validation.Validation

/**
 * SSTP (PPP over TLS) outbound editor, following the OpenConnect page layout:
 * the primary fields on the screen, the full option set through the Raw JSON preference.
 * Field keys match the Sstp outbound properties one to one.
 */
class SstpSettingsActivity : BindingSettingsActivity<Sstp>() {

    override fun createEntity() = Sstp()
    override val preferencesResource = R.xml.sstp_preferences

    init {
        pbm.text("name")
        pbm.text("server")
        pbm.int("serverPort")
        pbm.text("username")
        pbm.text("password")
        pbm.int("mtu")
        pbm.text("idle_timeout")
        pbm.text("server_name")
        pbm.bool("insecure")
    }

    override fun PreferenceFragmentCompat.onPreferencesCreated() {
        portInput("serverPort")
        numberInput("mtu")
        passwordSummary("password")
    }

    override fun ValidationForm.bindValidation() {
        bind("mtu", Validation.Rules.int(0, 65535))
    }

}
