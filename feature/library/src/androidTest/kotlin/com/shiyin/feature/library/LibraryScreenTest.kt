package com.shiyin.feature.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.shiyin.core.designsystem.theme.ShiyinTheme
import com.shiyin.core.model.Song
import com.shiyin.core.model.SongSort
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 列表项的信息密度是产品契约的一部分：
 * 标题、歌手·专辑、时长三者必须同时可见，否则用户在列表里无法判断要不要点。
 */
class LibraryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val songs = listOf(
        Song(
            id = 1,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            albumId = 1,
            durationMs = 269_000,
            uri = "content://media/1",
        ),
    )

    private val contentState = LibraryUiState.Content(
        songs = songs,
        sort = SongSort.TITLE,
        favoriteIds = emptySet(),
        totalDurationMs = 269_000,
    )

    // Spec: SPEC-LIB-05
    @Test
    fun song_row_shows_title_artist_album_and_duration() {
        composeRule.setContent {
            ShiyinTheme(dynamicColor = false) {
                LibraryScreen(
                    state = contentState,
                    onSortChange = {},
                    onSongClick = {},
                    onToggleFavorite = {},
                    onAddToPlaylist = {},
                    onRequestPermission = {},
                )
            }
        }

        composeRule.onNodeWithText("晴天").assertIsDisplayed()
        composeRule.onNodeWithText("周杰伦 · 叶惠美").assertIsDisplayed()
        composeRule.onNodeWithText("4:29").assertIsDisplayed()
    }

    // Spec: SPEC-LIB-05
    @Test
    fun favorite_button_invokes_callback() {
        var favoriteClicked = false

        composeRule.setContent {
            ShiyinTheme(dynamicColor = false) {
                LibraryScreen(
                    state = contentState,
                    onSortChange = {},
                    onSongClick = {},
                    onToggleFavorite = { favoriteClicked = true },
                    onAddToPlaylist = {},
                    onRequestPermission = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("收藏").performClick()

        assertTrue(favoriteClicked)
    }

    // Spec: SPEC-LIB-02
    @Test
    fun permission_failure_shows_permission_copy_not_empty_library() {
        composeRule.setContent {
            ShiyinTheme(dynamicColor = false) {
                LibraryScreen(
                    state = LibraryUiState.Failed(com.shiyin.core.common.ErrorKind.PERMISSION),
                    onSortChange = {},
                    onSongClick = {},
                    onToggleFavorite = {},
                    onAddToPlaylist = {},
                    onRequestPermission = {},
                )
            }
        }

        composeRule.onNodeWithText("没有读取媒体的权限").assertIsDisplayed()
        composeRule.onNodeWithText("去授权").assertIsDisplayed()
    }
}
