"""Small synthetic fixtures test the checker, not the Android application."""
import json
import struct
import unittest
from validate import validate

def fixture(still=False, invalid_joint=False, bad_times=False, no_skin=False):
    times=[0,0 if bad_times else 1]
    positions=[0,0,0,0 if still else 1,0,0]
    binary=struct.pack("<8f",*(times+positions))
    d={"asset":{"version":"2.0"},"buffers":[{"byteLength":len(binary)}],
       "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":8},
                      {"buffer":0,"byteOffset":8,"byteLength":24}],
       "accessors":[{"bufferView":0,"componentType":5126,"count":2,"type":"SCALAR"},
                    {"bufferView":1,"componentType":5126,"count":2,"type":"VEC3"}],
       "nodes":[{"mesh":0,"skin":0},{}],
       "skins":[{"joints":[2 if invalid_joint else 1]}] if not no_skin else [],
       "meshes":[{"primitives":[{"attributes":{"POSITION":0,"JOINTS_0":0,"WEIGHTS_0":0}}]}],
       "animations":[{"name":"synthetic-test","channels":[{"sampler":0,"target":{"node":1,"path":"translation"}}],
                       "samplers":[{"input":0,"output":1}]}]}
    data=json.dumps(d).encode()
    data+=b" "*((-len(data))%4)
    return (struct.pack("<4sII",b"glTF",2,12+8+len(data)+8+len(binary))+
            struct.pack("<I4s",len(data),b"JSON")+data+struct.pack("<I4s",len(binary),b"BIN\0")+binary)

class ValidatorTest(unittest.TestCase):
    def test_motion(self):
        r=validate(fixture())
        self.assertEqual(r["changing_joint_channels"],1)
        self.assertEqual(r["duration_seconds"],1)
    def test_still_rejected(self):
        with self.assertRaises(ValueError): validate(fixture(still=True))
    def test_bad_joint_rejected(self):
        with self.assertRaises(ValueError): validate(fixture(invalid_joint=True))
    def test_bad_times_rejected(self):
        with self.assertRaises(ValueError): validate(fixture(bad_times=True))
    def test_no_skin_rejected(self):
        with self.assertRaises(ValueError): validate(fixture(no_skin=True))
    def test_truncated_rejected(self):
        with self.assertRaises(ValueError): validate(fixture()[:-1])

if __name__=="__main__":
    unittest.main()
