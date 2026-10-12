/*
 * Copyright (C) 2026 AuroraOS
 *
 * Hide-applist-style checkbox picker for privexec grant / stealth pause lists.
 */
package com.custom.settings.fragments

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.SearchView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.settings.R
import com.google.android.material.appbar.AppBarLayout
import org.json.JSONArray
import org.json.JSONObject

class AuroraPrivexecAppPickerSettings : Fragment(R.layout.hide_applist_layout) {
    private lateinit var packageManager: PackageManager
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: AppListAdapter
    private lateinit var packageList: List<PackageInfo>

    private var appBarLayout: AppBarLayout? = null
    private var searchText = ""
    private var showSystem = false
    private var showOverlay = false
    private var optionsMenu: Menu? = null
    private var pickerMode = MODE_GRANT

    override fun onStart() {
        super.onStart()
        updateOptionsMenu()
        activity?.invalidateOptionsMenu()
    }

    @SuppressLint("QueryPermissionsNeeded")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickerMode = arguments?.getString(ARG_MODE) ?: MODE_GRANT
        setHasOptionsMenu(true)
        requireActivity().title = getString(
            if (pickerMode == MODE_STEALTH) {
                R.string.aurora_privexec_stealth_list_title
            } else {
                R.string.aurora_privexec_grant_list_title
            }
        )
        appBarLayout = requireActivity().findViewById(R.id.app_bar)
        packageManager = requireContext().packageManager
        packageList = packageManager.getInstalledPackages(PackageManager.MATCH_ANY_USER)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = AppListAdapter()
        recyclerView =
            view.findViewById<RecyclerView>(R.id.user_list_view).also {
                it.layoutManager = LinearLayoutManager(context)
                it.adapter = adapter
            }
        refreshList()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        if (activity == null) return
        optionsMenu = menu
        inflater.inflate(R.menu.hide_applist_menu, menu)
        val searchMenuItem = menu.findItem(R.id.search)
        searchMenuItem.setOnActionExpandListener(
            object : MenuItem.OnActionExpandListener {
                override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                    appBarLayout?.setExpanded(false, false)
                    ViewCompat.setNestedScrollingEnabled(recyclerView, false)
                    return true
                }

                override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                    appBarLayout?.setExpanded(false, false)
                    ViewCompat.setNestedScrollingEnabled(recyclerView, true)
                    return true
                }
            }
        )
        (searchMenuItem.actionView as SearchView).apply {
            queryHint = getString(R.string.search_apps)
            setOnQueryTextListener(
                object : SearchView.OnQueryTextListener {
                    override fun onQueryTextSubmit(query: String) = false
                    override fun onQueryTextChange(newText: String): Boolean {
                        searchText = newText
                        if (isAdded) refreshList()
                        return true
                    }
                }
            )
        }
        updateOptionsMenu()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.show_system, R.id.hide_system -> {
                showSystem = !showSystem
                if (!showSystem) showOverlay = false
                refreshList()
            }
            R.id.show_overlay, R.id.hide_overlay -> {
                showOverlay = !showOverlay
                refreshList()
            }
        }
        updateOptionsMenu()
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        updateOptionsMenu()
    }

    override fun onDestroyOptionsMenu() {
        optionsMenu = null
    }

    private fun updateOptionsMenu() {
        val menu = optionsMenu ?: return
        menu.findItem(R.id.show_system).isVisible = !showSystem
        menu.findItem(R.id.hide_system).isVisible = showSystem
        menu.findItem(R.id.show_overlay).isVisible = showSystem && !showOverlay
        menu.findItem(R.id.hide_overlay).isVisible = showSystem && showOverlay
    }

    private fun getInitialCheckedList(): List<String> {
        return if (pickerMode == MODE_STEALTH) loadStealthPkgs() else loadGrantedPkgs()
    }

    private fun onListUpdate(packageName: String, isChecked: Boolean) {
        if (packageName.isBlank()) return
        if (pickerMode == MODE_STEALTH) {
            saveStealth(packageName, isChecked)
        } else {
            saveGranted(packageName, isChecked)
        }
    }

    private fun loadGrantedPkgs(): List<String> {
        val raw = Settings.Secure.getString(
            requireContext().contentResolver, SECURE_GRANTED
        )
        if (raw.isNullOrBlank() || raw == "null") {
            return listOf(DEFAULT_INSTALLERX)
        }
        return parsePkgList(raw)
    }

    private fun saveGranted(packageName: String, isChecked: Boolean) {
        val next = loadGrantedPkgs().toMutableList()
        if (isChecked) {
            if (!next.contains(packageName)) next.add(packageName)
        } else {
            next.remove(packageName)
        }
        val arr = JSONArray()
        next.sorted().forEach { arr.put(it) }
        Settings.Secure.putString(
            requireContext().contentResolver, SECURE_GRANTED, arr.toString()
        )
    }

    private fun loadStealthPkgs(): List<String> {
        val raw = Settings.Secure.getString(
            requireContext().contentResolver, SECURE_STEALTH
        ) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                when (val v = arr.opt(i)) {
                    is String -> v.trim().takeIf { it.isNotEmpty() }
                    is JSONObject -> v.optString("pkg").trim().takeIf { it.isNotEmpty() }
                    else -> null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveStealth(packageName: String, isChecked: Boolean) {
        val raw = Settings.Secure.getString(
            requireContext().contentResolver, SECURE_STEALTH
        ) ?: ""
        val arr = try {
            if (raw.isBlank()) JSONArray() else JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        val next = JSONArray()
        var found = false
        for (i in 0 until arr.length()) {
            val v = arr.opt(i)
            val pkg = when (v) {
                is String -> v.trim()
                is JSONObject -> v.optString("pkg").trim()
                else -> ""
            }
            if (pkg.isEmpty()) continue
            if (pkg == packageName) {
                found = true
                if (isChecked) next.put(if (v is JSONObject) v else jsonPkg(pkg, "ask"))
            } else {
                next.put(v)
            }
        }
        if (isChecked && !found) {
            next.put(jsonPkg(packageName, "ask"))
        }
        Settings.Secure.putString(
            requireContext().contentResolver, SECURE_STEALTH, next.toString()
        )
    }

    private fun jsonPkg(pkg: String, mode: String): JSONObject {
        return JSONObject().put("pkg", pkg).put("mode", mode)
    }

    private fun parsePkgList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                when (val v = arr.opt(i)) {
                    is String -> v.trim().takeIf { it.isNotEmpty() }
                    is JSONObject -> v.optString("pkg").trim().takeIf { it.isNotEmpty() }
                    else -> null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun refreshList() {
        if (!isAdded) return
        val hidden = resources.getStringArray(R.array.hide_applist_hidden_apps).toList()
        var list =
            packageList.filter {
                val ai = it.applicationInfo ?: return@filter false
                val pkg = ai.packageName
                if (pkg == "org.auroraos.privexec" || pkg == "android"
                    || pkg.startsWith("com.android.systemui")
                    || pkg.contains("android.settings")
                    || pkg in hidden
                ) {
                    return@filter false
                }
                if (!showSystem) {
                    !ai.isSystemApp()
                } else if (!showOverlay) {
                    !ai.isResourceOverlay()
                } else {
                    true
                }
            }.filter { getLabel(it).contains(searchText, ignoreCase = true) }
        list = list.sortedBy { getLabel(it) }
        if (::adapter.isInitialized) {
            adapter.submitList(list.map { appInfoFromPackageInfo(it) })
        }
    }

    private fun appInfoFromPackageInfo(packageInfo: PackageInfo) =
        AppInfo(
            packageInfo.packageName,
            getLabel(packageInfo),
            packageInfo.applicationInfo!!.loadIcon(packageManager),
        )

    private fun getLabel(packageInfo: PackageInfo) =
        packageInfo.applicationInfo!!.loadLabel(packageManager).toString()

    private fun ApplicationInfo.isSystemApp(): Boolean =
        (flags and ApplicationInfo.FLAG_SYSTEM) != 0

    private fun ApplicationInfo.isResourceOverlay(): Boolean =
        (privateFlags and ApplicationInfo.PRIVATE_FLAG_IS_RESOURCE_OVERLAY) != 0

    private inner class AppListAdapter : ListAdapter<AppInfo, AppListViewHolder>(itemCallback) {
        private val selected = mutableSetOf<String>()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            AppListViewHolder(
                layoutInflater.inflate(R.layout.hide_applist_list_item, parent, false)
            )

        override fun onBindViewHolder(holder: AppListViewHolder, position: Int) {
            val app = getItem(position)
            holder.label.text = app.label
            holder.packageName.text = app.packageName
            holder.icon.setImageDrawable(app.icon)
            holder.checkBox.isChecked = selected.contains(app.packageName)
            holder.itemView.setOnClickListener {
                val nowChecked = !selected.contains(app.packageName)
                if (nowChecked) selected.add(app.packageName) else selected.remove(app.packageName)
                onListUpdate(app.packageName, nowChecked)
                notifyItemChanged(position)
            }
        }

        override fun submitList(list: List<AppInfo>?) {
            selected.clear()
            selected.addAll(getInitialCheckedList())
            super.submitList(list)
        }
    }

    private class AppListViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.app_icon)
        val label: TextView = itemView.findViewById(R.id.app_name)
        val packageName: TextView = itemView.findViewById(R.id.package_name)
        val checkBox: CheckBox = itemView.findViewById(R.id.check_box)
    }

    private data class AppInfo(val packageName: String, val label: String, val icon: Drawable)

    companion object {
        const val ARG_MODE = "aurora_privexec_picker_mode"
        const val MODE_GRANT = "grant"
        const val MODE_STEALTH = "stealth"
        const val SECURE_GRANTED = "aurora_privexec_granted"
        const val SECURE_STEALTH = "aurora_privexec_stealth_apps"
        const val DEFAULT_INSTALLERX = "com.rosan.installer.x.revived"

        private val itemCallback =
            object : DiffUtil.ItemCallback<AppInfo>() {
                override fun areItemsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo.packageName == newInfo.packageName

                override fun areContentsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo == newInfo
            }
    }
}
