import unittest
from batch import extract, pin, MAX_ARCHIVE

class MetadataTests(unittest.TestCase):
    def setUp(self):
        self.repo = "owner/repo"
        self.data = {"sha":"a"*40, "cardData":{"license":"openrail"},
                     "siblings":[{"rfilename":"Voice.zip","lfs":{"sha256":"b"*64,"size":60_000_000}},
                                 {"rfilename":"readme.md"},{"rfilename":"Other.pth"}]}
        self.c = dict(id="test-community",title="Test (community)",category="Cartoons",
                      repo=self.repo,filename="Voice.zip",expected_repository_license="openrail",
                      evaluation_only=True,target=160,reference_url="https://example.com",
                      reference_variant_note="Identity unverified")
    def test_metadata(self):
        r=extract(self.repo,self.data)
        self.assertEqual(len(r),2)
        self.assertFalse(r[0]["site_equivalence"])
        self.assertIsNone(r[1]["sha256"])
    def test_pin(self):
        r=pin(self.c,extract(self.repo,self.data))
        self.assertEqual(r["revision"],"a"*40)
        self.assertEqual(r["sha256"],"b"*64)
        self.assertEqual(r["bytes"],60_000_000)
    def test_blocked(self):
        for field,value in [("expected_repository_license","mit"),("filename","missing.zip"),
                            ("target",999),("id","../escape"),("evaluation_only",False)]:
            with self.subTest(field=field):
                with self.assertRaises(ValueError):
                    pin(dict(self.c,**{field:value}),extract(self.repo,self.data))
    def test_oversize_or_no_hash(self):
        for value in (MAX_ARCHIVE+1, 0):
            self.data["siblings"][0]["lfs"]["size"]=value
            with self.assertRaises(ValueError):
                pin(self.c,extract(self.repo,self.data))
        self.data["siblings"][0]["lfs"]={"size":60_000_000}
        with self.assertRaises(ValueError):
            pin(self.c,extract(self.repo,self.data))
if __name__=="__main__":
    unittest.main()
