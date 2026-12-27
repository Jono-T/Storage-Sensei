package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.example.R

/**
 * Local vector drawable wrappers for icons previously pulled from material-icons-extended.
 * Removing material-icons-extended trims ~30 MB of uncompressed vector assets from debug APKs.
 */
object SenseiIcons {
    val OpenInNew: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_open_in_new)
    val Sort: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_sort)

    val OutlinedDescription: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_outlined_description)
    val OutlinedFolder: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_outlined_folder)
    val OutlinedGridView: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_outlined_grid_view)
    val OutlinedPieChart: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_outlined_pie_chart)
    val OutlinedSpaceDashboard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_outlined_space_dashboard)

    val AccountTree: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_account_tree)
    val Android: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_android)
    val Apps: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_apps)
    val AudioFile: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_audio_file)
    val AutoAwesome: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_auto_awesome)
    val AutoDelete: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_auto_delete)
    val CheckBox: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_check_box)
    val CleaningServices: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_cleaning_services)
    val Compare: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_compare)
    val ContentCopy: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_content_copy)
    val CreateNewFolder: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_create_new_folder)
    val DarkMode: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_dark_mode)
    val DeleteOutline: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_delete_outline)
    val DeleteSweep: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_delete_sweep)
    val Description: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_description)
    val FileDownload: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_file_download)
    val Folder: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_folder)
    val FolderOff: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_folder_off)
    val FolderOpen: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_folder_open)
    val FolderZip: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_folder_zip)
    val GridView: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_grid_view)
    val Image: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_image)
    val InsertDriveFile: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_insert_drive_file)
    val Layers: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_layers)
    val LightMode: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_light_mode)
    val Memory: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_memory)
    val MoreHoriz: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_more_horiz)
    val Palette: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_palette)
    val PhoneAndroid: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_phone_android)
    val PieChart: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_pie_chart)
    val Schedule: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_schedule)
    val SdCard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_sd_card)
    val SearchOff: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_search_off)
    val Shield: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_shield)
    val SpaceDashboard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_space_dashboard)
    val Speed: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_speed)
    val StopCircle: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_stop_circle)
    val Storage: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_storage)
    val Terminal: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_terminal)
    val TrendingDown: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_trending_down)
    val TrendingUp: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_trending_up)
    val Usb: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_usb)
    val VideoFile: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_video_file)
    val Visibility: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_visibility)
    val VisibilityOff: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_visibility_off)
    val Whatshot: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.ic_rounded_whatshot)
}
