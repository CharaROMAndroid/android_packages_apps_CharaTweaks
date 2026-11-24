/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: GPL-3.0
 */

package com.crdroid.settings

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SearchView
import android.widget.TextView

import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2

import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

import com.crdroid.settings.fragments.*

import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator

import kotlin.math.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class crDroidSettingsLayout : SettingsPreferenceFragment() {

    private var pager: ViewPager2? = null
    private var tabs: TabLayout? = null
    private var mediator: TabLayoutMediator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        requireActivity().setTitle(R.string.crdroid_settings_title)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val root = inflater.inflate(R.layout.crdroid_settings, container, false)

        tabs = root.findViewById(R.id.tabs)
        pager = root.findViewById(R.id.pager)

        val adapter = object : FragmentStateAdapter(this) {
            private val cachedPositions = java.util.BitSet(getItemCount())

            init {
                savedInstanceState?.also {
                    childFragmentManager.fragments.forEach { frag ->
                        frag.arguments?.takeIf { it.containsKey(ADAPTER_POSITION_ARG) }?.let {
                            cachedPositions.set(it.getInt(ADAPTER_POSITION_ARG))
                        }
                    }
                }?.takeIf { cachedPositions.cardinality() > 1 }?.let {
                    // After a config change, unbound (offscreen) fragments are flagged for removal
                    // by FragmentManager unless revisited/rebound before the view pager's GC pass
                    childFragmentManager.registerFragmentLifecycleCallbacks(
                        object : FragmentManager.FragmentLifecycleCallbacks() {
                            override fun onFragmentDestroyed(fm: FragmentManager, f: Fragment) {
                                f.takeIf { it.isRemoving() }
                                    ?.arguments
                                    ?.takeIf { it.containsKey(ADAPTER_POSITION_ARG) }
                                    ?.let { cachedPositions.clear(it.getInt(ADAPTER_POSITION_ARG)) }
                            }
                        },
                        false /*recursive*/
                    )
                }
            }

            fun isItemRangeCached(startPos: Int, endPos: Int): Boolean {
                // Returns true if NO bits are 0 inside the provided range
                if (startPos < endPos) {
                    return cachedPositions.nextClearBit(startPos) > endPos
                }
                return cachedPositions.previousClearBit(startPos) < endPos
            }

            override fun getItemCount(): Int = TAB_TITLES.size

            override fun createFragment(position: Int): Fragment = when (position) {
                0 -> StatusBar()
                1 -> QuickSettings()
                2 -> LockScreen()
                3 -> Buttons()
                4 -> UserInterface()
                5 -> Notifications()
                6 -> Sound()
                7 -> Miscellaneous()
                8 -> About()
                else -> StatusBar()
            }.also {
                cachedPositions.set(position)
                // Use fragment arguments to restore the adapter position after a config change
                it.arguments = (it.arguments ?: Bundle(1)).apply {
                    putInt(ADAPTER_POSITION_ARG, position)
                }
            }

            override fun onAttachedToRecyclerView(rv: RecyclerView) {
                super.onAttachedToRecyclerView(rv)
                rv.setItemViewCacheSize(getItemCount())
            }
        }

        pager!!.adapter = adapter

        mediator = TabLayoutMediator(tabs!!, pager!!) { tab, position ->
            tab.setText(TAB_TITLES[position])
        }.also { it.attach() }

        // Extend the tabs layout to support smooth navigation across uncached pages and avoid lags
        tabs!!.clearOnTabSelectedListeners()
        tabs!!.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val newPos = tab.position
                val currPos = pager!!.currentItem.takeIf { it != newPos } ?: return
                val direction = (newPos - currPos).sign
                val offscreenPageLimit = pager!!.offscreenPageLimit.coerceAtLeast(1)
                val maxIndex = adapter.itemCount - 1
                // ViewPager2 does a 3-page pre-jump to nearby items on longs jumps
                val rangeBegin = currPos.coerceIn(newPos - 3, newPos + 3)
                val rangeEnd = (newPos + direction * offscreenPageLimit).coerceIn(0, maxIndex)
                // Use smooth scrolling (default behavior) only if no page prefetching is expected
                // (i.e., if all pages along the scroll path, including offscreen ones, have already
                // been visited and cached); otherwise, "snap" directly to the target page
                if (adapter.isItemRangeCached(rangeBegin, rangeEnd)) {
                    pager!!.setCurrentItem(newPos)
                } else {
                    pager!!.setCurrentItemWithSnapScroll(newPos)
                }
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        return root
    }

    override fun onDestroyView() {
        mediator?.detach()
        mediator = null
        pager = null
        tabs = null
        super.onDestroyView()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        menu.add(0, MENU_SEARCH, 0, R.string.charatweaks_search_this_page)
            .setIcon(android.R.drawable.ic_menu_search)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, MENU_RESET, 0, R.string.reset_settings_title)
            .setIcon(R.drawable.ic_reset)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_SEARCH) {
            if (!childFragmentManager.isStateSaved
                && childFragmentManager.findFragmentByTag(SEARCH_DIALOG_TAG) == null) {
                PageSearchDialog().apply {
                    arguments = Bundle().apply {
                        putInt(ADAPTER_POSITION_ARG, pager?.currentItem ?: 0)
                    }
                }.show(childFragmentManager, SEARCH_DIALOG_TAG)
            }
            return true
        }
        if (item.itemId == MENU_RESET) {
            showResetAllDialog(requireContext())
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun searchPage(position: Int): SettingsPreferenceFragment? {
        if (pager?.currentItem != position) return null
        return childFragmentManager.fragments
            .filterIsInstance<SettingsPreferenceFragment>()
            .firstOrNull {
                it.arguments?.getInt(ADAPTER_POSITION_ARG, -1) == position
                    && it.view != null
            }
    }

    // Walk the live tree, not XML or an independent index. The adapter position also excludes
    // collapsed children and rows that cannot currently be reached on this page.
    private fun searchablePreferences(page: SettingsPreferenceFragment): List<Preference> {
        val root = page.preferenceScreen ?: return emptyList()
        val adapter = page.listView?.adapter as? PreferenceGroupAdapter ?: return emptyList()
        val result = mutableListOf<Preference>()
        fun visit(group: PreferenceGroup) {
            for (index in 0 until group.preferenceCount) {
                val preference = group.getPreference(index)
                if (!preference.isVisible) continue
                if (preference is PreferenceGroup && preference !is PreferenceScreen) {
                    // Categories report disabled even when their children are enabled.
                    visit(preference)
                } else if (preference.isEnabled && preference.isSelectable
                    && !preference.title.isNullOrBlank()
                    && adapter.getPreferenceAdapterPosition(preference) != RecyclerView.NO_POSITION) {
                    result.add(preference)
                }
                // A nested PreferenceScreen is a destination row, not part of this page's tree.
            }
        }
        visit(root)
        return result
    }

    class PageSearchDialog : DialogFragment() {
        private var query = ""
        private var searchView: SearchView? = null
        private var resultsView: ListView? = null
        private var resultsAdapter: ArrayAdapter<Preference>? = null
        private var observedAdapter: RecyclerView.Adapter<*>? = null
        private val results = mutableListOf<Preference>()
        private val refresh = Runnable { refreshResults() }
        private val observer = object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = scheduleRefresh()
            override fun onItemRangeChanged(start: Int, count: Int) = scheduleRefresh()
            override fun onItemRangeChanged(start: Int, count: Int, payload: Any?) =
                scheduleRefresh()
            override fun onItemRangeInserted(start: Int, count: Int) = scheduleRefresh()
            override fun onItemRangeRemoved(start: Int, count: Int) = scheduleRefresh()
            override fun onItemRangeMoved(from: Int, to: Int, count: Int) = scheduleRefresh()
        }

        private fun page(): SettingsPreferenceFragment? =
            (parentFragment as? crDroidSettingsLayout)?.searchPage(
                requireArguments().getInt(ADAPTER_POSITION_ARG))

        override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
            query = savedInstanceState?.getString(QUERY_STATE).orEmpty()
            val context = requireContext()
            val content = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            val search = SearchView(context).apply {
                isIconified = false
                queryHint = getString(R.string.charatweaks_search_this_page)
                setQuery(query, false)
            }
            searchView = search
            content.addView(search)
            val empty = TextView(context).apply {
                setText(R.string.charatweaks_search_no_results)
                gravity = android.view.Gravity.CENTER
                val padding = (24 * resources.displayMetrics.density).toInt()
                setPadding(padding, padding, padding, padding)
            }
            content.addView(empty)
            val list = ListView(context)
            resultsView = list
            resultsAdapter = object : ArrayAdapter<Preference>(
                context, android.R.layout.simple_list_item_2, android.R.id.text1, results
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val row = super.getView(position, convertView, parent)
                    val preference = getItem(position)!!
                    row.findViewById<TextView>(android.R.id.text1).text = preference.title
                    row.findViewById<TextView>(android.R.id.text2).apply {
                        text = preference.summary
                        visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
                    }
                    return row
                }
            }
            list.adapter = resultsAdapter
            list.emptyView = empty
            // Bound the result list on small/landscape displays; the dialog handles the IME.
            content.addView(list, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                minOf((320 * resources.displayMetrics.density).toInt(),
                    resources.displayMetrics.heightPixels / 3)))
            list.setOnItemClickListener { _, _, position, _ ->
                val preference = results.getOrNull(position) ?: return@setOnItemClickListener
                val host = parentFragment as? crDroidSettingsLayout
                    ?: return@setOnItemClickListener
                val page = page() ?: return@setOnItemClickListener
                // Availability can change while the dialog is open. Never activate a setting
                // from the result list, or navigate to a stale/disabled/hidden row.
                if (host.searchablePreferences(page).none { it === preference }) {
                    refreshResults()
                    return@setOnItemClickListener
                }
                dismiss()
                page.scrollToPreference(preference)
                val recycler = page.listView
                recycler?.post {
                    val adapter = recycler.adapter as? PreferenceGroupAdapter
                    val rowPosition = adapter?.getPreferenceAdapterPosition(preference)
                        ?: RecyclerView.NO_POSITION
                    if (rowPosition != RecyclerView.NO_POSITION) {
                        recycler.findViewHolderForAdapterPosition(rowPosition)?.itemView
                            ?.performAccessibilityAction(
                                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                    }
                }
            }
            search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextChange(newText: String): Boolean {
                    query = newText
                    refreshResults()
                    return true
                }

                override fun onQueryTextSubmit(text: String): Boolean {
                    search.clearFocus()
                    return true
                }
            })
            return AlertDialog.Builder(context)
                .setTitle(R.string.charatweaks_search_this_page)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .create()
        }

        override fun onResume() {
            super.onResume()
            // The pager and its restored child preference views are ready by this point.
            scheduleRefresh()
        }

        private fun scheduleRefresh() {
            resultsView?.removeCallbacks(refresh)
            resultsView?.post(refresh)
        }

        private fun refreshResults() {
            val page = page()
            val adapter = page?.listView?.adapter
            if (observedAdapter !== adapter) {
                observedAdapter?.unregisterAdapterDataObserver(observer)
                observedAdapter = adapter
                adapter?.registerAdapterDataObserver(observer)
            }
            val host = parentFragment as? crDroidSettingsLayout
            val terms = query.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            results.clear()
            if (page != null && host != null) {
                results.addAll(host.searchablePreferences(page).filter { preference ->
                    val text = "${preference.title?.toString().orEmpty()} ${preference.summary?.toString().orEmpty()}"
                    terms.all { text.contains(it, ignoreCase = true) }
                })
            }
            resultsAdapter?.notifyDataSetChanged()
        }

        override fun onSaveInstanceState(outState: Bundle) {
            outState.putString(QUERY_STATE, query)
            super.onSaveInstanceState(outState)
        }

        override fun onDestroyView() {
            observedAdapter?.unregisterAdapterDataObserver(observer)
            observedAdapter = null
            resultsView?.removeCallbacks(refresh)
            searchView?.setOnQueryTextListener(null)
            searchView = null
            resultsView = null
            resultsAdapter = null
            results.clear()
            super.onDestroyView()
        }
    }

    private fun showResetAllDialog(context: Context) {
        AlertDialog.Builder(context)
            .setTitle(R.string.reset_settings_title)
            .setMessage(R.string.reset_settings_message)
            .setPositiveButton(R.string.ok) { _, _ -> resetAll(context) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun resetAll(context: Context) {
        lifecycleScope.launch(Dispatchers.Default) {
            Buttons.reset(context)
            LockScreen.reset(context)
            Miscellaneous.reset(context)
            Navigation.reset(context)
            Notifications.reset(context)
            QuickSettings.reset(context)
            Sound.reset(context)
            StatusBar.reset(context)
            UserInterface.reset(context)

            withContext(Dispatchers.Main) {
                requireActivity().finish()
                startActivity(requireActivity().intent)
            }
        }
    }

    override fun getMetricsCategory(): Int =
        MetricsProto.MetricsEvent.CRDROID_SETTINGS

    companion object {
        private const val MENU_RESET = Menu.FIRST
        private const val MENU_SEARCH = Menu.FIRST + 1
        private const val SEARCH_DIALOG_TAG = "charatweaks_page_search"
        private const val QUERY_STATE = "page_search_query"

        private val TAB_TITLES = intArrayOf(
            R.string.statusbar_title,
            R.string.quicksettings_title,
            R.string.lockscreen_title,
            R.string.button_title,
            R.string.ui_title,
            R.string.notifications_title,
            R.string.sound_title,
            R.string.misc_title,
            R.string.about_crdroid
        )

        private const val ADAPTER_POSITION_ARG = "view_pager_adapter_pos"
    }
}

/** Reusable drawable to "snapshot" views. */
private class ViewDrawable(
    resources: android.content.res.Resources,
    val height: Int,
    val width: Int
) : BitmapDrawable(resources, Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)) {
    private val canvas = Canvas(bitmap!!)

    init { setBounds(0, 0, width, height) }

    fun snapshot(view: View) {
        bitmap!!.eraseColor(Color.TRANSPARENT)
        view.draw(canvas)
    }

    fun recycle() {
        bitmap!!.recycle()
    }
}

private val FAST_OUT_SLOW_IN_INTERPOLATOR = FastOutSlowInInterpolator()
/** An optimized version of [ViewPager2.setCurrentItem] that smoothly "snaps" from the old to the
 * new page without triggering intermediate page prefetching, which causes UI stuttering/jank. */
private fun ViewPager2.setCurrentItemWithSnapScroll(position: Int) {
    if (currentItem == position || width == 0 || height == 0) return
    val direction = (position - currentItem).sign
    val fadeInOut = kotlin.math.abs(currentItem - position) > 1 // Enable fade only in long jumps
    val overlayDrawable = (tag as? ViewDrawable).let { oldDrawable ->
        oldDrawable
            ?.takeIf { it.width == width && it.height == height } // Handle screen rotation
            ?: ViewDrawable(resources, height, width).also {
                tag = it
                oldDrawable?.recycle()
            }
    }
    // Preemptively set a temporarily transformer to animate the "snap" effect between pages
    setPageTransformer { view, _ ->
        if (currentItem != position) {
            overlayDrawable.snapshot(view) // Snapshot the old page view before it will disappear
            return@setPageTransformer
        }
        setPageTransformer(null)
        overlay.add(overlayDrawable) // Place the old page on top before the new page will appear
        // Prepare the animation (the old page view/overlay will animate with it)
        view.translationX = direction * view.width.toFloat()
        if (fadeInOut) view.alpha = 0f
        view.animate()
            .translationX(0f)
            .also { if (fadeInOut) it.alpha(1f) }
            .setDuration(resources.getInteger(android.R.integer.config_shortAnimTime).toLong())
            .setInterpolator(FAST_OUT_SLOW_IN_INTERPOLATOR)
            .setUpdateListener { anim ->
                if (currentItem != position) {
                    anim.cancel() // Abort! User swiped to a different page during transition
                } else if (anim.animatedFraction > 0f) {
                    val offset = (view.translationX - direction * view.width).toInt()
                    overlayDrawable.setBounds(offset, 0, offset + view.width, view.height)
                    if (fadeInOut) {
                        overlayDrawable.alpha = ((1f - anim.animatedFraction) * 255).toInt()
                    }
                    invalidate()
                }
            }
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    overlayDrawable.let {
                        overlay.remove(it)
                        it.setBounds(0, 0, view.width, view.height)
                        it.alpha = 255
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    view.translationX = 0f
                    view.alpha = 1f
                }
            })
    }
    setCurrentItem(position, /* smoothScroll */ false)
}
