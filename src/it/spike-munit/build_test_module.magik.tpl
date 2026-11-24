#% text_encoding = iso8859_1
_package user

## Spike: compile a *_test module the way build_munit_jar.magik compiles munit.
## generic_builder.build_one() cannot target *_test modules (discover_modules skips them),
## but module_source_files() reads <project_root>/<unit>/load_list.txt for any unit name.
_block
  majestik:runtime_driver.run("${builderPath}")
  _local gb << majestik:generic_builder.new("${modulesDir}", "${libsDir}")
  _local files << gb.module_source_files("${moduleName}")
  sw:write_error("=== compiling ", "${moduleName}", " (", files.size, " files) ===")
  _local compiler << majestik:magik_compiler.new()
  compiler.skip_execute? << _true
  _for f _over files.fast_elements()
  _loop
    sw:write_error("  + ", f)
    _local an_input_stream << sw:external_text_input_stream.new(f)
    _local a_text << sw:magik_text.new_from_stream(an_input_stream)
    compiler.compile_magik_text(a_text, _false, f, "${moduleName}")
  _endloop
  majestik:magik_jar_file_creator.write_jar("${libsDir}/${moduleName}.jar", "majestik", "${moduleName}", "1", compiler.compiled_class_entries)
  sw:write_error("MAJESTIK_BUILD_COMPLETE ${moduleName}")
_endblock
$
