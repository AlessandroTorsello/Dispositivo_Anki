#!/usr/bin/env python3
"""Telefono finto per provare il dispositivo senza l'app Android.

Si collega via Bluetooth (da PC) al dispositivo in modalita' sync, stampa il registro delle
risposte, e carica alcune carte di prova rese con Pillow. Utile per il primo collaudo.

    pip install bleak pillow
    python tools/fake_phone.py            # cerca AnkiPocket-xxxx e sincronizza
    python tools/fake_phone.py --render   # salva solo le bitmap di prova in PNG (senza BLE)
"""
import argparse
import asyncio
import json
import struct
import time
import zlib

from PIL import Image, ImageDraw, ImageFont

SVC = "6b4d0001-3671-4110-b5ab-29ee6f756a20"
RX = "6b4d0002-3671-4110-b5ab-29ee6f756a20"
TX = "6b4d0003-3671-4110-b5ab-29ee6f756a20"
W = 416

DECKS = [
    {"id": 1001, "name": "Biologia", "new": 0, "lrn": 0, "rev": 3},
    {"id": 1002, "name": "Biologia::Cellula", "new": 2, "lrn": 0, "rev": 0},
    {"id": 1003, "name": "Chimica", "new": 1, "lrn": 1, "rev": 1},
]
CARDS = [
    (1, 1001, 2, "Qual è la funzione dei ribosomi?", "Sintesi proteica (traduzione dell'mRNA)."),
    (2, 1001, 2, "Dove avviene il ciclo di Krebs?", "Nella matrice mitocondriale."),
    (3, 1001, 2, "Cosa trasporta il tRNA?", "Amminoacidi verso il ribosoma, appaiando l'anticodone al codone."),
    (4, 1002, 0, "La membrana plasmatica è un doppio strato di [...]", "La membrana plasmatica è un doppio strato di fosfolipidi."),
    (5, 1002, 0, "Organello con DNA proprio oltre al nucleo?", "Mitocondri (e cloroplasti nelle cellule vegetali)."),
    (6, 1003, 0, "Numero di Avogadro", "6,022 × 10^23 mol^-1"),
    (7, 1003, 1, "pH di una soluzione 10^-3 M di HCl", "pH = 3"),
    (8, 1003, 2, "Legge dei gas perfetti", "pV = nRT\n\nCarta lunga per provare lo scorrimento:\n" + "\n".join(f"riga {i}" for i in range(1, 25))),
]


def font(size):
    for name in ("DejaVuSans.ttf", "arial.ttf", "Arial.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            pass
    return ImageFont.load_default()


def wrap(draw, text, f, width):
    lines = []
    for para in text.split("\n"):
        line = ""
        for word in para.split(" "):
            cand = (line + " " + word).strip()
            if draw.textlength(cand, font=f) > width and line:
                lines.append(line)
                line = word
            else:
                line = cand
        lines.append(line)
    return lines


def render(front, back=None):
    f = font(19)
    probe = ImageDraw.Draw(Image.new("1", (W, 10)))
    blocks = [wrap(probe, front, f, W - 12)]
    if back is not None:
        blocks.append(None)  # linea di separazione
        blocks.append(wrap(probe, back, f, W - 12))
    h = 8
    for b in blocks:
        h += 12 if b is None else 24 * len(b)
    h = max(h + 8, 212)
    img = Image.new("1", (W, h), 1)
    d = ImageDraw.Draw(img)
    y = 6
    for b in blocks:
        if b is None:
            d.line((6, y + 5, W - 6, y + 5), fill=0)
            y += 12
            continue
        for line in b:
            d.text((6, y), line, font=f, fill=0)
            y += 24
    return img


def bitmap_msg(cid, side, img, comp=1):
    w, h = img.size
    # PIL "1": bit 1 = bianco; il protocollo vuole bit 1 = nero -> inverti
    raw = bytes(b ^ 0xFF for b in img.tobytes())
    data = zlib.compress(raw, 9) if comp else raw
    hdr = struct.pack("<IBHHBBB", cid & 0xFFFFFFFF, side, w, h, 1, comp, 0)
    assert len(hdr) == 12
    return b"\x02" + hdr + data


def frames(msg, mtu):
    chunk = mtu - 3 - 1
    out = []
    for off in range(0, len(msg), chunk):
        flags = (1 if off == 0 else 0) | (2 if off + chunk >= len(msg) else 0)
        out.append(bytes([flags]) + msg[off:off + chunk])
    return out


async def run(name_prefix):
    from bleak import BleakClient, BleakScanner

    print("Cerco il dispositivo (tieni premuto MENU per la modalita' sync)...")
    dev = await BleakScanner.find_device_by_filter(lambda d, ad: (d.name or "").startswith(name_prefix), timeout=30)
    if not dev:
        print("Non trovato.")
        return
    inbox = asyncio.Queue()
    buf = bytearray()

    def on_notify(_, data):
        nonlocal buf
        if data[0] & 1:
            buf = bytearray()
        buf += data[1:]
        if data[0] & 2:
            if buf[0] == 1:
                inbox.put_nowait(json.loads(buf[1:].decode()))
            buf = bytearray()

    async with BleakClient(dev) as cl:
        mtu = max(23, min(cl.mtu_size, 247))
        print("Collegato a", dev.name, "MTU", mtu)

        async def send(msg: bytes):
            for fr in frames(msg, mtu):
                await cl.write_gatt_char(RX, fr, response=False)
                await asyncio.sleep(0.005)

        async def send_json(o):
            await send(b"\x01" + json.dumps(o).encode())

        async def recv(t, timeout=20):
            while True:
                m = await asyncio.wait_for(inbox.get(), timeout)
                if m.get("t") == "err":
                    print("ERRORE dal dispositivo:", m)
                if m.get("t") == t:
                    return m

        await cl.start_notify(TX, on_notify)
        print("hello:", await recv("hello"))
        await send_json({"t": "get_log"})
        log = await recv("log")
        for e in log["items"]:
            print("  risposta:", e)
        if log["items"]:
            await send_json({"t": "log_ok", "upto": max(e["seq"] for e in log["items"])})
        await send_json({"t": "time", "now": int(time.time())})
        await send_json({"t": "decks", "items": DECKS})
        items = []
        for cid, deck, q, fr, bk in CARDS:
            h = zlib.crc32((fr + "|" + bk).encode())
            items.append({"cid": cid, "deck": deck, "h": h, "q": q, "ivl": ["<1m", "6m", "1g", "4g"]})
        await send_json({"t": "manifest", "items": items})
        need = (await recv("need"))["cids"]
        print("Il dispositivo chiede", len(need), "carte")
        for cid, deck, q, fr, bk in CARDS:
            if cid not in need:
                continue
            await send_json({"t": "card", "cid": cid})
            await send(bitmap_msg(cid, 0, render(fr)))
            await send(bitmap_msg(cid, 1, render(fr, bk)))
            await recv("ack")
            print("  carta", cid, "ok")
        await send_json({"t": "done"})
        print(await recv("done_ok"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--render", action="store_true", help="salva le bitmap di prova in PNG e termina")
    ap.add_argument("--name", default="AnkiPocket")
    a = ap.parse_args()
    if a.render:
        for cid, _, _, fr, bk in CARDS:
            render(fr).save(f"card{cid}_front.png")
            render(fr, bk).save(f"card{cid}_back.png")
        print("PNG salvati")
        return
    asyncio.run(run(a.name))


if __name__ == "__main__":
    main()
