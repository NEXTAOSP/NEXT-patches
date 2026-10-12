/*
 * Copyright (C) 2026 AuroraOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.custom.settings.fragments

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.UserInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.UserManager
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
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.internal.logging.nano.MetricsProto
import com.android.internal.util.voltage.HideAppListUtils
import com.android.internal.util.voltage.HideAppListCache
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settingslib.widget.LayoutPreference
import com.google.android.material.appbar.AppBarLayout

/** BKA-style list UI for HideAppListSettings. */
class HideAppListSettings : SettingsPreferenceFragment() {

    private lateinit var activityManager: ActivityManager
    private lateinit var packageManager: PackageManager
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: AppListAdapter
    private lateinit var packageList: List<PackageInfo>
    private lateinit var userManager: UserManager
    private lateinit var userInfos: List<UserInfo>

    private var appBarLayout: AppBarLayout? = null
    private var searchText = ""
    private var showSystem = false
    private var showOverlay = false
    private var optionsMenu: Menu? = null

    override fun onStart() {
        super.onStart()
        updateOptionsMenu()
        activity?.invalidateOptionsMenu()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.aurora_hide_list, rootKey)
        setHasOptionsMenu(true)
        requireActivity().title = getString(R.string.aurora_hide_applist_title)
        appBarLayout = requireActivity().findViewById(R.id.app_bar)
        activityManager =
            requireContext().getSystemService(ActivityManager::class.java) as ActivityManager
        packageManager = requireContext().packageManager
        packageList =
            try {
                packageManager.getInstalledPackages(PackageManager.MATCH_ANY_USER)
            } catch (_: Exception) {
                packageManager.getInstalledPackages(0)
            }
        userManager = UserManager.get(requireContext())
        userInfos = userManager.getUsers()
    }

    @SuppressLint("QueryPermissionsNeeded")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = AppListAdapter()
        val host =
            findPreference<LayoutPreference>("aurora_hide_list_layout")
                ?: return
        recyclerView =
            host.findViewById<RecyclerView>(R.id.apps_list).also {
                it.layoutManager = LinearLayoutManager(context)
                it.adapter = adapter
            }
        refreshList()
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    private fun getInitialCheckedList(): List<String> {
        val flattenedString =
            Settings.Secure.getString(requireContext().contentResolver, getKey())
        if (!flattenedString.isNullOrBlank()) {
            return flattenedString.split(",").filter { it.isNotBlank() }
        }
        return HideAppListUtils.getApps(requireContext().contentResolver).toList()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        if (activity == null) return
        optionsMenu = menu
        inflater.inflate(R.menu.aurora_hide_list_menu, menu)
        menu.findItem(R.id.show_system).isVisible = !showSystem
        menu.findItem(R.id.hide_system).isVisible = showSystem
        menu.findItem(R.id.show_overlay).isVisible = showSystem && !showOverlay
        menu.findItem(R.id.hide_overlay).isVisible = showSystem && showOverlay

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

    private fun updateOptionsMenu() {
        val menu = optionsMenu ?: return
        menu.findItem(R.id.show_system).isVisible = !showSystem
        menu.findItem(R.id.hide_system).isVisible = showSystem
        menu.findItem(R.id.show_overlay).isVisible = showSystem && !showOverlay
        menu.findItem(R.id.hide_overlay).isVisible = showSystem && showOverlay
    }

    private fun onListUpdate(packageName: String, isChecked: Boolean) {
        if (packageName.isBlank()) return
        val cr = requireContext().contentResolver
        for (info in userInfos) {
            val utils = HideAppListUtils()
            if (isChecked) {
                utils.addApp(requireContext(), packageName, info.id)
            } else {
                utils.removeApp(requireContext(), packageName, info.id)
            }
            HideAppListCache.invalidate(cr)
        }
        try {
            activityManager.forceStopPackage(packageName)
        } catch (_: Exception) {
        }
    }

    private fun getKey(): String = Settings.Secure.HIDE_APPLIST

    private fun refreshList() {
        if (!isAdded) return
        val hiddenFromPicker =
            resources.getStringArray(R.array.bka_hide_list_hidden_apps).asList()
        var list =
            packageList
                .filter {
                    val pkg = it.applicationInfo!!.packageName
                    if (pkg in hiddenFromPicker) return@filter false
                    if (!showSystem) {
                        !it.applicationInfo!!.isSystemApp() &&
                            !pkg.contains("android.settings")
                    } else {
                        if (!showOverlay) {
                            !pkg.contains("android.settings") &&
                                !it.applicationInfo!!.isResourceOverlay()
                        } else {
                            !pkg.contains("android.settings")
                        }
                    }
                }
                .filter { getLabel(it).contains(searchText, ignoreCase = true) }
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
        private val selectedIndices = mutableSetOf<Int>()
        private var initialList = getInitialCheckedList().toMutableList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            AppListViewHolder(
                layoutInflater.inflate(R.layout.aurora_rom_hide_exclude_list_item, parent, false)
            )

        override fun onBindViewHolder(holder: AppListViewHolder, position: Int) {
            val app = getItem(position)
            holder.label.text = app.label
            holder.packageName.text = app.packageName
            holder.icon.setImageDrawable(app.icon)
            holder.itemView.setOnClickListener {
                if (selectedIndices.contains(position)) {
                    selectedIndices.remove(position)
                    onListUpdate(app.packageName, false)
                } else {
                    selectedIndices.add(position)
                    onListUpdate(app.packageName, true)
                }
                notifyItemChanged(position)
            }
            if (initialList.contains(app.packageName)) {
                initialList.remove(app.packageName)
                selectedIndices.add(position)
            }
            holder.checkBox.isChecked = selectedIndices.contains(position)
        }

        override fun submitList(list: List<AppInfo>?) {
            initialList = getInitialCheckedList().toMutableList()
            selectedIndices.clear()
            super.submitList(list)
        }
    }

    private class AppListViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.icon)
        val label: TextView = itemView.findViewById(R.id.label)
        val packageName: TextView = itemView.findViewById(R.id.packageName)
        val checkBox: CheckBox = itemView.findViewById(R.id.checkBox)
    }

    private data class AppInfo(val packageName: String, val label: String, val icon: Drawable)

    companion object {
        private val itemCallback =
            object : DiffUtil.ItemCallback<AppInfo>() {
                override fun areItemsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo.packageName == newInfo.packageName

                override fun areContentsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo == newInfo
            }
    }
}
