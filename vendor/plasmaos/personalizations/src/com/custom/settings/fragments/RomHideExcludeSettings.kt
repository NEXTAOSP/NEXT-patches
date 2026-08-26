/*
 * Copyright (C) 2026 PlasmaOS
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
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.internal.util.plasmaos.RomHideExcludeUtils
import com.android.settings.R
import com.google.android.material.appbar.AppBarLayout

/** Per-app exemption from bionic ROM-hide hooks ({@code custom_rom_hide}). */
class RomHideExcludeSettings : Fragment(R.layout.plasma_rom_hide_exclude_layout) {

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

    @SuppressLint("QueryPermissionsNeeded")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        requireActivity().title = getString(R.string.plasma_rom_hide_exclude_title)
        appBarLayout = requireActivity().findViewById(R.id.app_bar)
        activityManager =
            requireContext().getSystemService(ActivityManager::class.java) as ActivityManager
        packageManager = requireContext().packageManager
        packageList = packageManager.getInstalledPackages(PackageManager.MATCH_ANY_USER)
        userManager = UserManager.get(requireContext())
        userInfos = userManager.getUsers()
        val cr = requireContext().contentResolver
        for (info in userInfos) {
            RomHideExcludeUtils.seedDefaultsIfUnset(cr, info.id)
        }
        RomHideExcludeUtils.syncRuntimeList(cr)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = AppListAdapter()
        recyclerView =
            view.findViewById<RecyclerView>(R.id.apps_list).also {
                it.layoutManager = LinearLayoutManager(context)
                it.adapter = adapter
            }
        refreshList()
    }

    private fun getInitialCheckedList(): List<String> {
        val flattenedString =
            Settings.Secure.getString(requireContext().contentResolver, getKey())
        if (!flattenedString.isNullOrBlank()) {
            return flattenedString.split(",").filter { it.isNotBlank() }
        }
        return RomHideExcludeUtils.getApps(requireContext().contentResolver).toList()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        if (activity == null) return
        optionsMenu = menu
        inflater.inflate(R.menu.hide_applist_menu, menu)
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
            if (isChecked) {
                RomHideExcludeUtils.addApp(cr, packageName, info.id)
            } else {
                RomHideExcludeUtils.removeApp(cr, packageName, info.id)
            }
        }
        try {
            activityManager.forceStopPackage(packageName)
        } catch (_: Exception) {
        }
    }

    private fun getKey(): String = Settings.Secure.ROM_HIDE_EXCLUDE_APPLIST

    private fun refreshList() {
        if (!isAdded) return
        val hiddenFromPicker =
            resources.getStringArray(R.array.rom_hide_exclude_hidden_apps).asList()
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
                layoutInflater.inflate(R.layout.plasma_rom_hide_exclude_list_item, parent, false)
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
