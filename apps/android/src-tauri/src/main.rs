// Entrada desktop (dev): no Android quem chama e mobile_entry_point.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    meetingpanel_android_lib::run()
}
