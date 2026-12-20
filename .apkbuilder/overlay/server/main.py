import io
import os

from fastapi import FastAPI, File, HTTPException, UploadFile
from fastapi.responses import Response
from PIL import Image
from rembg import new_session, remove

# اختار الموديل: birefnet-general (الأدق) | birefnet-general-lite (أخف وأسرع)
# birefnet-portrait (للوجوه) | birefnet-massive (الأقوى بس ثقيل)
MODEL_NAME = os.getenv("MODEL_NAME", "birefnet-general")
MAX_SIZE_MB = 15
MAX_SIDE = 2048  # تصغير الصور الكبيرة حتى ما ياكل رام

app = FastAPI(title="Background Remover")

# الموديل ينحمّل مرة وحدة عند تشغيل السيرفر
session = new_session(MODEL_NAME)


@app.get("/")
def health():
    return {"status": "ok", "model": MODEL_NAME}


@app.post("/remove-bg")
def remove_bg(file: UploadFile = File(...)):
    # def عادية (مو async) حتى FastAPI يشغلها بـ thread منفصل ولا يتجمد السيرفر
    data = file.file.read()

    if len(data) > MAX_SIZE_MB * 1024 * 1024:
        raise HTTPException(413, f"الصورة اكبر من {MAX_SIZE_MB}MB")

    try:
        img = Image.open(io.BytesIO(data)).convert("RGBA")
    except Exception:
        raise HTTPException(400, "الملف مو صورة صالحة")

    if max(img.size) > MAX_SIDE:
        img.thumbnail((MAX_SIDE, MAX_SIDE), Image.LANCZOS)

    result = remove(img, session=session)  # يرجع PIL Image شفاف

    out = io.BytesIO()
    result.save(out, format="PNG")
    return Response(content=out.getvalue(), media_type="image/png")
