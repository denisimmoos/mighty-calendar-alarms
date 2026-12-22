// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import androidx.annotation.Nullable;

import com.best.deskclock.utils.WidgetUtils;

import java.util.Map;
import java.util.Set;

/**
 * The type in which the app reads each of its settings. A restore uses it to leave out a value that a
 * damaged backup has with another type: reading it would crash the app at every start.
 *
 * <p>A new setting belongs here too; PreferenceTypesTest fails for one that is missing.</p>
 */
public final class PreferenceTypes {

    private static final Set<String> BOOLEANS = Set.of(
        "key_advanced_audio_playback", "key_alarm_display_text_shadow", "key_alarm_log_all_checks",
        "key_analog_widget_default_dial_color", "key_analog_widget_default_hour_hand_color",
        "key_analog_widget_default_minute_hand_color", "key_analog_widget_default_second_hand_color",
        "key_analog_widget_with_second_hand", "key_appbar_expanded", "key_auto_night_accent_color",
        "key_auto_routing_to_external_audio_device", "key_automatic_home_clock",
        "key_calendar_alarm_permission_notified", "key_card_background", "key_card_border",
        "key_contacts_permission_asked", "key_debug_orange_accent_applied", "key_default_world_city_seeded",
        "key_digital_widget_apply_horizontal_padding",
        "key_digital_widget_customize_background_corner_radius",
        "key_digital_widget_default_background_color", "key_digital_widget_default_city_clock_color",
        "key_digital_widget_default_city_name_color", "key_digital_widget_default_city_note_color",
        "key_digital_widget_default_clock_color", "key_digital_widget_default_date_color",
        "key_digital_widget_default_next_alarm_color", "key_digital_widget_default_next_alarm_title_color",
        "key_digital_widget_display_background", "key_digital_widget_display_date",
        "key_digital_widget_display_next_alarm", "key_digital_widget_display_next_alarm_title",
        "key_digital_widget_display_text_shadow", "key_digital_widget_display_text_uppercase",
        "key_digital_widget_display_top_date", "key_digital_widget_hide_am_pm",
        "key_digital_widget_seconds_displayed", "key_digital_widget_world_cities_displayed",
        "key_display_alarm_action_message", "key_display_alarm_second_hand", "key_display_clock_seconds",
        "key_display_compact_timers", "key_display_debug_settings", "key_display_keep_android_open", "key_display_low_alarm_volume_warning",
        "key_display_ringtone_title", "key_display_text_uppercase", "key_display_timer_end_time",
        "key_display_timer_ringtone_title", "key_display_timer_state_indicator",
        "key_display_timezone_globe", "key_display_warning_before_deleting_timer",
        "key_enable_alarm_blur_effect", "key_enable_city_note", "key_enable_foreground_service",
        "key_enable_local_logging", "key_essential_permissions_granted", "key_enable_timer_blur_effect", "key_fade_transitions",
        "key_invert_timer_button_positions", "key_is_first_launch", "key_keep_screen_on",
        "key_location_permission_asked", "key_morning_agenda_enabled",
        "key_next_alarm_widget_apply_horizontal_padding",
        "key_next_alarm_widget_customize_background_corner_radius",
        "key_next_alarm_widget_default_alarm_color", "key_next_alarm_widget_default_alarm_title_color",
        "key_next_alarm_widget_default_background_color", "key_next_alarm_widget_default_title_color",
        "key_next_alarm_widget_display_background", "key_next_alarm_widget_display_text_shadow",
        "key_next_alarm_widget_display_text_uppercase", "key_single_timer_mode", "key_system_media_volume",
        "key_tab_indicator", "key_task_list_bring_back", "key_tasker_permission_asked",
        "key_timer_disk_vibrate_every_five_minutes", "key_timer_disk_vibrate_every_minute",
        "key_timer_display_text_shadow", "key_timer_flip_action", "key_timer_power_button_action",
        "key_timer_shake_action", "key_timer_vibrate", "key_timer_volume_buttons_action",
        "key_today_widget_stats_screen", "key_today_widget_upcoming_only", "key_toolbar_title",
        "key_transparent_background_for_expired_timer", "key_vertical_widget_apply_horizontal_padding",
        "key_vertical_widget_customize_background_corner_radius",
        "key_vertical_widget_default_background_color", "key_vertical_widget_default_date_color",
        "key_vertical_widget_default_hours_color", "key_vertical_widget_default_minutes_color",
        "key_vertical_widget_default_next_alarm_color", "key_vertical_widget_display_background",
        "key_vertical_widget_display_date", "key_vertical_widget_display_next_alarm",
        "key_vertical_widget_display_text_shadow", "key_vertical_widget_display_text_uppercase",
        "key_vibrations", "key_widget_stats_enabled"
    );

    private static final Set<String> INTEGERS = Set.of(
        "key_alarm_analog_clock_size", "key_alarm_background_amoled_color", "key_alarm_background_color",
        "key_alarm_blur_intensity", "key_alarm_clock_color", "key_alarm_digital_clock_font_size",
        "key_alarm_log_keep_days", "key_alarm_notification_reminder", "key_alarm_second_hand_color",
        "key_alarm_shadow_color", "key_alarm_shadow_offset", "key_alarm_title_color",
        "key_alarm_title_font_size_pref", "key_analog_clock_size", "key_analog_widget_custom_dial_color",
        "key_analog_widget_custom_hour_hand_color", "key_analog_widget_custom_minute_hand_color",
        "key_analog_widget_custom_second_hand_color", "key_calendar_sync_interval_minutes",
        "key_deleted_profiles_keep", "key_digital_clock_font_size",
        "key_digital_widget_background_corner_radius", "key_digital_widget_custom_background_color",
        "key_digital_widget_custom_city_clock_color", "key_digital_widget_custom_city_name_color",
        "key_digital_widget_custom_city_note_color", "key_digital_widget_custom_clock_color",
        "key_digital_widget_custom_date_color", "key_digital_widget_custom_next_alarm_color",
        "key_digital_widget_custom_next_alarm_title_color", "key_digital_widget_maximum_clock_font_size",
        "key_dismiss_button_color", "key_expired_timer_indicator_color", "key_external_audio_device_volume",
        "key_missed_timer_indicator_color", "key_morning_agenda_minutes",
        "key_next_alarm_widget_background_corner_radius", "key_next_alarm_widget_custom_alarm_color",
        "key_next_alarm_widget_custom_alarm_title_color", "key_next_alarm_widget_custom_background_color",
        "key_next_alarm_widget_custom_title_color", "key_next_alarm_widget_maximum_font_size",
        "key_paused_timer_indicator_color", "key_ringtone_title_color", "key_running_timer_indicator_color",
        "key_series_finished_days", "key_shake_intensity", "key_snooze_selector_text_color",
        "key_snooze_title_color", "key_snooze_zone_color", "key_task_list_bring_back_every",
        "key_task_list_bring_back_signal", "key_task_list_bring_back_stop",
        "key_timer_add_time_button_value", "key_timer_auto_silence_duration", "key_timer_blur_intensity",
        "key_timer_ringtone_title_color", "key_timer_shadow_color", "key_timer_shadow_offset",
        "key_timer_shake_intensity", "key_timer_volume_crescendo_duration",
        "key_vertical_widget_background_corner_radius", "key_vertical_widget_custom_background_color",
        "key_vertical_widget_custom_date_color", "key_vertical_widget_custom_hours_color",
        "key_vertical_widget_custom_minutes_color", "key_vertical_widget_custom_next_alarm_color",
        "key_vertical_widget_maximum_clock_font_size", "key_wifi_seen_minutes", "next_stopwatch_id",
        "next_timer_id", "number_of_cities", "selected_stopwatch_id", "selected_tab", "sort_preference",
        "sw_lap_num", "sw_state"
    );

    private static final Set<String> LONGS = Set.of(
        "key_calendar_alarm_last_check", "key_calendar_alarm_next_check", "key_default_calendar_id",
        "key_morning_agenda_off_until", "key_morning_agenda_shown_day", "key_series_last_calendar_id",
        "key_task_list_bring_back_off_until", "key_task_lists_last_id", "key_widget_stats_off_until",
        "next_ringtone_id", "sw_accum_time", "sw_start_time", "sw_wall_clock_time"
    );

    private static final Set<String> TEXTS = Set.of(
        "key_accent_color", "key_alarm_background_image", "key_alarm_clock_dial",
        "key_alarm_clock_dial_material", "key_alarm_clock_second_hand", "key_alarm_clock_style",
        "key_alarm_font", "key_analog_widget_clock_dial", "key_analog_widget_clock_second_hand",
        "key_clock_dial", "key_clock_dial_material", "key_clock_second_hand", "key_clock_style",
        "key_dark_mode", "key_default_alarm_ringtone", "key_default_calendar_account",
        "key_default_calendar_name", "key_default_calendar_type", "key_digital_clock_font",
        "key_flip_action", "key_general_font", "key_home_time_zone", "key_language_code",
        "key_night_accent_color", "key_power_button", "key_shake_action", "key_sort_cities",
        "key_sort_timer", "key_sw_font", "key_sw_volume_down_action",
        "key_sw_volume_down_action_after_long_press", "key_sw_volume_up_action",
        "key_sw_volume_up_action_after_long_press", "key_tab_animation", "key_tab_title_visibility",
        "key_tab_to_display", "key_task_list_file_sources", "key_task_lists", "key_theme",
        "key_timer_background_image", "key_timer_creation_view_style", "key_timer_disk_signal",
        "key_timer_disk_vibrate_count", "key_timer_duration_font", "key_timer_ringtone", "key_timer_style",
        "key_vibration_pattern", "key_volume_button_setting", "timerOrder"
    );

    private static final Set<String> LISTS = Set.of(
        "key_visible_tabs", "ringtone_ids", "stopwatches_list", "timers_list"
    );

    /** Settings with an id or number behind their name, for example one per timer. */
    private static final Map<String, Class<?>> NUMBERED = Map.ofEntries(
        Map.entry("delete_after_use_", Boolean.class),
        Map.entry("show_styled_repeat_day_", Boolean.class),
        Map.entry("sw_lap_num_", Integer.class),
        Map.entry("sw_state_", Integer.class),
        Map.entry("timer_state_", Integer.class),
        Map.entry("sw_accum_time_", Long.class),
        Map.entry("sw_lap_time_", Long.class),
        Map.entry("sw_start_time_", Long.class),
        Map.entry("sw_wall_clock_time_", Long.class),
        Map.entry("timer_original_timet_", Long.class),
        Map.entry("timer_setup_timet_", Long.class),
        Map.entry("timer_start_time_", Long.class),
        Map.entry("timer_time_left_", Long.class),
        Map.entry("timer_wall_clock_time_", Long.class),
        Map.entry("city_id_", String.class),
        Map.entry("key_city_note_", String.class),
        Map.entry("ringtone_title_", String.class),
        Map.entry("ringtone_uri_", String.class),
        Map.entry("sw_label_", String.class),
        Map.entry("timer_button_time", String.class),
        Map.entry("timer_disk_vibration_", String.class),
        Map.entry("timer_label_", String.class)
    );

    private PreferenceTypes() {
    }

    /**
     * @return Boolean, Integer, Long, String or Set; {@code null} for a setting the app doesn't know
     */
    @Nullable
    public static Class<?> typeOf(String key) {
        if (BOOLEANS.contains(key)) {
            return Boolean.class;
        }
        if (INTEGERS.contains(key)) {
            return Integer.class;
        }
        if (LONGS.contains(key)) {
            return Long.class;
        }
        if (TEXTS.contains(key)) {
            return String.class;
        }
        if (LISTS.contains(key)) {
            return Set.class;
        }
        if (key.endsWith(WidgetUtils.WIDGET_COUNT)) {
            return Integer.class;
        }
        for (Map.Entry<String, Class<?>> entry : NUMBERED.entrySet()) {
            if (key.startsWith(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }
}
