"""يجهز modnet.onnx و ppmatting.onnx داخل مجلد out/ ويتأكد إنهم يشتغلون قبل النشر."""
import hashlib, os, subprocess, sys, urllib.request
import numpy as np

OUT = os.path.abspath("out")
WORK = os.path.abspath("work")
SEG = os.path.join(WORK, "PaddleSeg")
COMMIT = "3c4db66de1d9d59d0628ed87590b6308a2f4aa2a"
MODNET_URL = "https://github.com/Zeyi-Lin/HivisionIDPhotos/releases/download/pretrained-model/modnet_photographic_portrait_matting.onnx"
MODNET_SHA = "07c308cf0fc7e6e8b2065a12ed7fc07e1de8febb7dc7839d7b7f15dd66584df9"
PP_URL = "https://paddleseg.bj.bcebos.com/matting/models/ppmatting-hrnet_w18-human_512.pdparams"


def run(*cmd, cwd=None):
    subprocess.run(cmd, cwd=cwd, check=True)


def sha(path):
    return hashlib.sha256(open(path, "rb").read()).hexdigest()


def fetch(url, path):
    if not os.path.exists(path):
        urllib.request.urlretrieve(url, path + ".tmp")
        os.rename(path + ".tmp", path)


os.makedirs(OUT, exist_ok=True)
os.makedirs(WORK, exist_ok=True)

modnet = os.path.join(OUT, "modnet.onnx")
fetch(MODNET_URL, modnet)
assert sha(modnet) == MODNET_SHA, "MODNet checksum mismatch"

if not os.path.isdir(SEG):
    run("git", "init", "-q", SEG)
    run("git", "fetch", "-q", "--depth", "1", "https://github.com/PaddlePaddle/PaddleSeg.git", COMMIT, cwd=SEG)
    run("git", "checkout", "-q", "FETCH_HEAD", cwd=SEG)
matting = os.path.join(SEG, "Matting")
cfg_dir = os.path.join(matting, "configs", "ppmatting")


def no_pretrained(src, dst, extra=None):
    lines = open(os.path.join(cfg_dir, src)).read().split("\n")
    lines = [l.split("pretrained:")[0] + "pretrained: null" if "pretrained: http" in l else l for l in lines]
    text = "\n".join(lines)
    if extra:
        text = text.replace(*extra)
    open(os.path.join(cfg_dir, dst), "w").write(text)


no_pretrained("ppmatting-hrnet_w48-distinctions.yml", "_base_app.yml")
no_pretrained("ppmatting-hrnet_w18-human_512.yml", "_app.yml", ("ppmatting-hrnet_w48-distinctions.yml", "_base_app.yml"))

ckpt = os.environ.get("PPM_CKPT") or os.path.join(WORK, "ppmatting.pdparams")
fetch(PP_URL, ckpt)

# set_dict يتجاهل الأوزان الناقصة بصمت، فنتأكد إن كل وزن موجود وبنفس الشكل
check = """
import sys, paddle
sys.path.insert(0, '.')
from paddleseg.cvlibs import manager
manager.BACKBONES._components_dict.clear(); manager.TRANSFORMS._components_dict.clear()
import ppmatting
from ppmatting.utils import Config, MatBuilder
net = MatBuilder(Config('configs/ppmatting/_app.yml')).model
sd = paddle.load(sys.argv[1])
bad = [k for k, v in net.state_dict().items() if k not in sd or list(sd[k].shape) != list(v.shape)]
assert not bad, 'missing weights: %d %s' % (len(bad), bad[:5])
"""
run(sys.executable, "-c", check, ckpt, cwd=matting)

export = os.path.join(WORK, "export")
run(sys.executable, "tools/export.py", "--config", "configs/ppmatting/_app.yml", "--model_path", ckpt,
    "--save_dir", export, "--input_shape", "1", "3", "512", "512", cwd=matting)
pp = os.path.join(OUT, "ppmatting.onnx")
run("paddle2onnx", "--model_dir", export, "--model_filename", "model.pdmodel", "--params_filename",
    "model.pdiparams", "--save_file", pp, "--opset_version", "16", "--enable_onnx_checker", "True")

# فحص حقيقي على صورة شخص: لازم النموذجين يتفقون على مكانه
import onnxruntime as ort
from skimage import data

x = ((data.astronaut().astype(np.float32) - 127.5) / 127.5).transpose(2, 0, 1)[None]


def alpha(path):
    s = ort.InferenceSession(path, providers=["CPUExecutionProvider"])
    return s.run(None, {s.get_inputs()[0].name: x})[0][0, 0]


a, b = alpha(pp) > 0.5, alpha(modnet) > 0.5
iou = (a & b).sum() / max(1, (a | b).sum())
print("PP-Matting coverage %.3f, agreement with MODNet %.3f" % (a.mean(), iou))
assert 0.05 < a.mean() < 0.95 and iou > 0.7, "PP-Matting output looks wrong"

open(pp + ".sha256", "w").write(sha(pp) + "\n")
print("done", os.listdir(OUT))
