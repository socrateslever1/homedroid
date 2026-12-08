import importlib.util, pathlib, tempfile, unittest
from unittest.mock import patch
spec=importlib.util.spec_from_file_location("verify",pathlib.Path(__file__).parent.parent/"tools/verify-release-signature.py")
module=importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
class Verify(unittest.TestCase):
    def test_normalizes(self):
        from types import SimpleNamespace
        output="Signer #1 certificate SHA-256 digest: "+":".join(["AB"]*32)+"\r\n"
        with patch.object(module.subprocess,"run",return_value=SimpleNamespace(stdout=output)):
            self.assertEqual(module.digest("apksigner",pathlib.Path("app.apk")),"ab"*32)
    def test_sdk_range_output(self):
        from types import SimpleNamespace
        output="Signer (minSdkVersion=28, maxSdkVersion=2147483647) certificate SHA-256 digest: "+"ab"*32+"\n"
        with patch.object(module.subprocess,"run",return_value=SimpleNamespace(stdout=output)):
            self.assertEqual(module.digest("apksigner",pathlib.Path("app.apk")),"ab"*32)
    def test_current_build_tools_output(self):
        from types import SimpleNamespace
        output = "V2 Signer: certificate SHA-256 digest: " + "ab"*32 + "\n"
        output += "V3 Signer: certificate SHA-256 digest: " + "ab"*32 + "\n"
        with patch.object(module.subprocess,"run",return_value=SimpleNamespace(stdout=output)):
            self.assertEqual(module.digest("apksigner",pathlib.Path("app.apk")),"ab"*32)
    def test_rejects_multiple_or_missing(self):
        from types import SimpleNamespace
        output="Signer #1 certificate SHA-256 digest: "+"ab"*32+"\n"
        for value in ["",output+output.replace("#1","#2").replace("ab"*32,"cd"*32)]:
            with patch.object(module.subprocess,"run",return_value=SimpleNamespace(stdout=value)):
                with self.assertRaises(SystemExit): module.digest("apksigner",pathlib.Path("app.apk"))
    def test_rejects_duplicate_abi_artifacts(self):
        with tempfile.TemporaryDirectory() as tmp:
            a = pathlib.Path(tmp) / "arm64.apk"
            b = pathlib.Path(tmp) / "universal.apk"
            a.write_bytes(b"same package")
            b.write_bytes(b"same package")
            with self.assertRaisesRegex(SystemExit, "identical APK bytes"):
                module.verify_distinct_apks([a, b])
            b.write_bytes(b"independent package")
            module.verify_distinct_apks([a, b])
            module.verify_distinct_apks([a])
if __name__=="__main__": unittest.main()
