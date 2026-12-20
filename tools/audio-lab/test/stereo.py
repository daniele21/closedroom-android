"""Four seconds of alternating synthetic tones. No input files or device data."""
import math
import struct
import sys
import wave

rate = 16000
with wave.open(sys.argv[1], 'wb') as audio:
    audio.setparams((2, 2, rate, 0, 'NONE', ''))
    for side in (0, 1, 0, 1):
        block = bytearray()
        for i in range(rate):
            gain = min(1, i / 320, (rate - 1 - i) / 320)
            x = round(gain * 2800 * math.sin(2 * math.pi * (440 << side) * i / rate))
            block += struct.pack('<hh', (0 if side else x), (x if side else 0))
        audio.writeframes(block)
