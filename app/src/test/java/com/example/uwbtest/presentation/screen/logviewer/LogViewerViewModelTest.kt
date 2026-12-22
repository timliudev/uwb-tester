package com.example.uwbtest.presentation.screen.logviewer

import android.util.Log
import com.example.uwbtest.domain.model.LogEntry
import com.example.uwbtest.presentation.screen.logviewer.LogViewerViewModel.LevelFilter
import com.example.uwbtest.util.AppLogger
import com.example.uwbtest.util.MainDispatcherExtension
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class LogViewerViewModelTest {

    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcher = MainDispatcherExtension()
    }

    @BeforeEach
    fun setUp() {
        AppLogger.clear()
    }

    @Test
    fun `init loads existing entries`() {
        AppLogger.d("A", "one")
        val vm = LogViewerViewModel()
        assertThat(vm.uiState.value.entries).hasSize(1)
        assertThat(vm.uiState.value.filter).isEqualTo(LevelFilter.All)
    }

    @Test
    fun `refresh picks up new entries`() {
        val vm = LogViewerViewModel()
        assertThat(vm.uiState.value.entries).isEmpty()
        AppLogger.i("A", "x")
        vm.refresh()
        assertThat(vm.uiState.value.entries).hasSize(1)
    }

    @Test
    fun `level filter hides lower levels`() {
        AppLogger.d("A", "d")
        AppLogger.i("A", "i")
        AppLogger.e("A", "e")
        val vm = LogViewerViewModel()

        vm.onFilterChanged(LevelFilter.Info)
        assertThat(vm.uiState.value.filtered.map { it.message }).containsExactly("i", "e")
        vm.onFilterChanged(LevelFilter.Error)
        assertThat(vm.uiState.value.filtered.map { it.message }).containsExactly("e")
    }

    @Test
    fun `search matches tag or message case-insensitively`() {
        AppLogger.d("Ranging", "started")
        AppLogger.d("Other", "UWB ready")
        AppLogger.d("Misc", "nothing")
        val vm = LogViewerViewModel()

        vm.onSearchChanged("ranging")
        assertThat(vm.uiState.value.filtered.map { it.tag }).containsExactly("Ranging")
        vm.onSearchChanged("uwb")
        assertThat(vm.uiState.value.filtered.map { it.tag }).containsExactly("Other")
    }

    @Test
    fun `blank search returns everything`() {
        AppLogger.d("A", "1")
        AppLogger.d("B", "2")
        val vm = LogViewerViewModel()
        vm.onSearchChanged("   ")
        assertThat(vm.uiState.value.filtered).hasSize(2)
    }

    @Test
    fun `filter and search combine`() {
        AppLogger.d("A", "match")
        AppLogger.e("A", "match")
        val vm = LogViewerViewModel()
        vm.onFilterChanged(LevelFilter.Warn)
        vm.onSearchChanged("match")
        assertThat(vm.uiState.value.filtered).hasSize(1)
        assertThat(vm.uiState.value.filtered[0].level).isEqualTo(Log.ERROR)
    }

    @Test
    fun `clearLogs empties buffer, entries and logcat text`() {
        AppLogger.d("A", "x")
        val vm = LogViewerViewModel()
        vm.clearLogs()
        assertThat(vm.uiState.value.entries).isEmpty()
        assertThat(vm.uiState.value.logcatText).isNull()
        assertThat(AppLogger.getEntries()).isEmpty()
    }

    @Test
    fun `getShareText contains report and no logcat section by default`() {
        AppLogger.d("A", "hello")
        val vm = LogViewerViewModel()
        val text = vm.getShareText()
        assertThat(text).contains("=== UWB Tester Log Export ===")
        assertThat(text).contains("hello")
        assertThat(text).doesNotContain("=== Logcat ===")
    }

    @Test
    fun `LevelFilter minLevels are ordered`() {
        val levels = LevelFilter.values().map { it.minLevel }
        assertThat(levels).isInOrder()
        assertThat(LevelFilter.Error.minLevel).isEqualTo(Log.ERROR)
    }

    @Test
    fun `UiState filtered on handcrafted entries`() {
        val entries = listOf(LogEntry(1, Log.WARN, "T", "m"), LogEntry(2, Log.DEBUG, "T", "m"))
        val state = LogViewerViewModel.UiState(entries = entries, filter = LevelFilter.Warn)
        assertThat(state.filtered).containsExactly(entries[0])
    }
}
