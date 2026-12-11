extends SceneTree
## Tests for the Android export plugin (plugin/export_scripts_template/export_plugin.gd). Run with the editor
## binary, since the export classes exist only in the editor:
##   godot --headless --editor --path plugin/test -s test_export_plugin.gd
## Exits with code 1 when a check fails.

const TEMPLATE := "../export_scripts_template/export_plugin.gd"

var _failures := 0


func _initialize() -> void:
	var path := ProjectSettings.globalize_path("res://").path_join(TEMPLATE).simplify_path()
	var plugin_script: GDScript = load(path)
	var android: EditorExportPlatform = ClassDB.instantiate("EditorExportPlatformAndroid")
	_check(android != null, "the Android export platform is there (run with --editor)")
	if android == null:
		quit(1)
		return
	var exporter := _exporter(plugin_script, "")
	_check(exporter._get_android_libraries(android, true).is_empty(), "no game id: no debug AAR")
	_check(exporter._get_android_libraries(android, false).is_empty(), "no game id: no release AAR")
	_check(exporter._get_android_dependencies(android, false).is_empty(), "no game id: no Gradle dependencies")
	_check(exporter._get_android_manifest_application_element_contents(android, false) == "",
			"no game id: no manifest entry pointing at the missing game_services_project_id string")
	exporter = _exporter(plugin_script, "  ")
	_check(exporter._get_android_manifest_application_element_contents(android, false) == "",
			"a game id of spaces counts as none")
	exporter = _exporter(plugin_script, "123456789012")
	_check(exporter._get_android_libraries(android, true) == PackedStringArray(["GodotPlayGameServices/bin/debug/GodotPlayGameServices-debug.aar"]),
			"with a game id: the debug AAR")
	_check(exporter._get_android_libraries(android, false) == PackedStringArray(["GodotPlayGameServices/bin/release/GodotPlayGameServices-release.aar"]),
			"with a game id: the release AAR")
	_check(exporter._get_android_dependencies(android, false).has("com.google.android.gms:play-services-games-v2:21.0.0"),
			"with a game id: the Play Games dependency")
	_check(exporter._get_android_manifest_application_element_contents(android, false).contains("com.google.android.gms.games.APP_ID"),
			"with a game id: the APP_ID manifest entry")
	print("%s" % ("all checks passed" if _failures == 0 else "%d checks failed" % _failures))
	quit(1 if _failures > 0 else 0)


## The export plugin with its preset's game id replaced by game_id.
func _exporter(plugin_script: GDScript, game_id: String) -> EditorExportPlugin:
	var stand_in := GDScript.new()
	stand_in.source_code = "extends \"%s\".AndroidExportPlugin\nvar id := %s\nfunc _game_id() -> String:\n\treturn id.strip_edges()\n" % [plugin_script.resource_path, var_to_str(game_id)]
	stand_in.reload()
	return stand_in.new()


func _check(condition: bool, message: String) -> void:
	if not condition:
		_failures += 1
		printerr("FAIL: ", message)
