package app.sofabrowser.ui

import android.app.Activity
import android.app.ActivityManager
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.widget.ImageView
import android.widget.LinearLayout
import app.sofabrowser.Prefs
import app.sofabrowser.R
import app.sofabrowser.SearchEngine
import app.sofabrowser.adblock.AdBlocker
import app.sofabrowser.browser.DownloadCodes
import app.sofabrowser.update.Updater

/**
 * First start: the user picks a search engine; Sofa doesn't pick one for them. Back leaves without choosing,
 * and the question comes back next time. Copies that no app store updates then ask whether to check for updates,
 * every copy offers "Stronger ad blocking" (unless it is on already) and asks whether to keep its filter lists up to
 * date. A question added in a later version (the list one after 1.1, the stronger one after 1.2.1) is asked on its own
 * the first time the new version starts.
 */
class SetupActivity : Activity() {

    private lateinit var prefs: Prefs
    /** What Back answers on the question shown, or null while choosing the engine. */
    private var onBack: (() -> Unit)? = null
    /** Stronger ad blocking was just turned on while list updates stay off (asked before): suggest them next. */
    private var suggestListUpdates = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        prefs = Prefs(this)
        if (!prefs.setupDone) askEngine() else next()
    }

    /** The next unanswered question, or back to browsing. */
    private fun next(): Unit = when {
        Updater.offered(this) && !prefs.updatesAsked -> askUpdates()
        // Before the list question, which then covers the two new lists too.
        offerStronger(this, prefs) -> askStronger()
        suggestListUpdates -> askSuggestedListUpdates()
        !prefs.listUpdatesAsked -> askListUpdates()
        offerCodes(prefs) -> askCodes()
        else -> finish()
    }

    private fun page(title: Int, subtitle: Int) = LinearLayout(this).apply {
        val p = Ui.p
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Ui.background(false)
        setPadding(96.px, 80.px, 96.px, 48.px)
        clipChildren = false
        addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher); A11y.skip(this) }, LinearLayout.LayoutParams(88.px, 88.px))
        addView(Ui.title(context).apply {
            text = getString(title)
            gravity = Gravity.CENTER
            setPadding(0, 28.px, 0, 0)
        })
        addView(Ui.text(context, 28, p.textMid).apply {
            text = getString(subtitle)
            gravity = Gravity.CENTER
            setPadding(0, 16.px, 0, 48.px)
        }, LinearLayout.LayoutParams(TEXT_WIDTH.px, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun askEngine() {
        val root = page(R.string.setup_title, R.string.setup_subtitle)
        val engines = Prefs.ENGINES
        engines.chunked(COLUMNS).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
            row.forEach { line.addView(card(it)) }
            root.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 28.px
            })
        }
        setContentView(root)
        // Start on the first card: the order is alphabetical, so focus favours no engine.
        root.findViewWithTag<LinearLayout>(engines.first().id)?.requestFocus()
    }

    /** Opt-in update checks. Saying no is the first, focused choice, and Back means no as well. */
    private fun askUpdates() = ask(R.string.updates_title, R.string.updates_text, R.string.updates_no, R.string.updates_yes,
        focusYes = false) { check ->
        prefs.checkUpdates = check
        prefs.updatesAsked = true
    }

    /**
     * Automatic filter list updates. Lists go stale within days, as ad networks keep changing addresses, so keeping them
     * up to date is the focused choice; Back means no.
     */
    private fun askListUpdates() = ask(R.string.list_updates_title, R.string.list_updates_text, R.string.list_updates_no,
        R.string.list_updates_yes, focusYes = true) { update ->
        prefs.autoUpdateLists = update
        prefs.listUpdatesAsked = true
        AdBlocker.get(this).refreshIfDue(update)
    }

    /**
     * "Stronger ad blocking", offered once: what it costs (two downloads, more memory) and that Settings changes it.
     * Turning it on is the focused choice, except on TVs Android calls low on memory; Back means not now.
     */
    private fun askStronger() = ask(R.string.stronger_offer_title, R.string.stronger_offer_text, R.string.stronger_offer_no,
        R.string.turn_on, focusYes = !(getSystemService(ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice) { on ->
        prefs.strongerAsked = true
        if (on) AdBlocker.get(this).setStronger(true)
        suggestListUpdates = on && prefs.listUpdatesAsked && !prefs.autoUpdateLists
    }

    /** As Settings does after turning Stronger ad blocking on: these lists change every few days. */
    private fun askSuggestedListUpdates() = ask(R.string.auto_update_suggest_title, R.string.auto_update_suggest,
        R.string.list_updates_no, R.string.turn_on, focusYes = true) { update ->
        suggestListUpdates = false
        prefs.autoUpdateLists = update
        if (update) AdBlocker.get(this).refreshIfDue(true)
    }

    /**
     * Download codes, offered once to every user, new or updating: few need them, and those who do look for them
     * first. Opt-in, so "Not now" has the focus and Back means not now.
     */
    private fun askCodes() = ask(R.string.codes_offer_title, R.string.codes_offer_text, R.string.codes_offer_no,
        R.string.codes_offer_yes, focusYes = false) { on ->
        prefs.downloadCodesAsked = true
        if (on) prefs.downloadCodes = DownloadCodes.AFTVNEWS.id
    }

    /** A yes-or-no page; [answer] runs once, then the next question follows. */
    private fun ask(title: Int, text: Int, noLabel: Int, yesLabel: Int, focusYes: Boolean, answer: (Boolean) -> Unit) {
        val choose = { yes: Boolean -> onBack = null; answer(yes); next() }
        onBack = { choose(false) }
        val root = page(title, text)
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val no = Ui.button(this, getString(noLabel), 32) { choose(false) }
        val yes = Ui.button(this, getString(yesLabel), 32) { choose(true) }
        listOf(no, yes).forEach {
            it.minWidth = 380.px
            buttons.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = 16.px
                marginEnd = 16.px
            })
        }
        root.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        (if (focusYes) yes else no).requestFocus()
    }

    private fun card(engine: SearchEngine) = LinearLayout(this).apply {
        val p = Ui.p
        tag = engine.id
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        background = Ui.fillSelector(p.card, p.cardFocused, 24)
        foreground = Ui.focusBorder(24)
        setPadding(28.px, 20.px, 24.px, 20.px)
        addView(EngineIcon.view(context, engine),
            LinearLayout.LayoutParams(64.px, 64.px).apply { marginEnd = 24.px })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val nameLine = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nameLine.addView(Ui.text(context, 32, p.text, bold = true).apply { text = engine.name; maxLines = 1 })
        if (engine.paid) {
            nameLine.addView(Ui.text(context, 18, Ui.BRAND).apply {
                text = getString(R.string.subscription)
                background = Ui.rounded(0x26FF8A3D, 8)
                setPadding(10.px, 4.px, 10.px, 4.px)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = 14.px })
        }
        texts.addView(nameLine)
        if (engine.tagline != 0) {
            texts.addView(Ui.text(context, 22, p.textWeak).apply {
                text = getString(engine.tagline)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 8.px, 0, 0)
            })
        }
        addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = LinearLayout.LayoutParams(CARD_WIDTH.px, 150.px).apply {
            marginStart = 14.px
            marginEnd = 14.px
        }
        Ui.focusScale(this)
        setOnClickListener { choose(engine) }
    }

    private fun choose(engine: SearchEngine) {
        if (!engine.paid) { save(engine); return }
        Ui.dialog(this).setTitle(engine.name)
            .setMessage(getString(R.string.setup_paid, engine.name))
            .setPositiveButton(getString(R.string.setup_use, engine.name)) { _, _ -> save(engine) }
            .setNegativeButton(R.string.setup_other, null)
            .show()
    }

    private fun save(engine: SearchEngine) {
        prefs.searchEngineId = engine.id
        prefs.setupDone = true
        next()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // Leaving without an engine closes Sofa; the question is asked again on the next start.
            onBack?.invoke() ?: finishAffinity()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        /** Whether a question is still unanswered, so Sofa opens this screen when it starts. */
        fun needed(context: android.content.Context, prefs: Prefs) =
            !prefs.setupDone || Updater.offered(context) && !prefs.updatesAsked || offerStronger(context, prefs) || !prefs.listUpdatesAsked ||
                offerCodes(prefs)

        /** Never offered, and never switched on in Settings in an earlier version (on now, or downloaded once). */
        private fun offerStronger(context: android.content.Context, prefs: Prefs) =
            !prefs.strongerAsked && !AdBlocker.strongerChosen(context)

        /** Never offered, never set in Settings, and not brought on by a settings backup. */
        private fun offerCodes(prefs: Prefs) = !prefs.downloadCodesAsked && prefs.downloadCodes.isEmpty()

        private const val COLUMNS = 4
        private const val CARD_WIDTH = 400
        private const val TEXT_WIDTH = 1300
    }
}
