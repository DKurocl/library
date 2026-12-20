fn main() {
    slint_build::compile_with_config("ui/app.slint", slint_build::CompilerConfiguration::new().with_style("fluent".into()))
        .expect("Slint UI");
    // The program's icon in Explorer, Start and the taskbar. Rust adds its own manifest (long paths, no elevation), and
    // winit makes the process per-monitor DPI aware, so Omni adds none.
    embed_resource::compile("omni.rc", embed_resource::NONE).manifest_optional().expect("resources");
}
