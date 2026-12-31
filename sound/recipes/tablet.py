"""Планшет и писк (на выбор): старая аппаратура. Живые записи: ламповое радио, эфир, термометр, квадрокоптер, замки."""
import sys
sys.path.insert(0, 'sound')
from kit import *

S = 'sound/raw/sonniss-gdc-2026/'
R = S + 'Sonic Bat - Vintage Radio/SBvr_'
power = trim(load(R + 'Power Button 003.wav'), -35)
wheel = trim(load(R + 'Mode Select Wheel 006.wav'), -35)
sweep = load(R + 'AM EQ Sweeping 002.wav', 20, 14)
ham = load(S + 'Epic Stock Media - Fake Advertisements and Radio Sound Effects Audio Construction Kit/COMStatic_Radio Ham Loop Static Hum Active Powered On Garbled Noise 01_ESM_FA.wav')
click = trim(load(S + 'Epic Stock Media - Board Game - Sound Set Kit for Tabletop and Digital Games/UIClick_UI Button Analog Vintage Double Click Neutral Dry Press 11_ESM_BG.wav'), -35)
latch = trim(load(S + 'Epic Stock Media - HD Lock And Mechanism Sound Design Kit/MECHLtch_Click Deep Mechanism Latch Button Nearfield Thunk 02_ESM_HDLM.wav'), -35)
beep = trim(load(S + 'InMotionAudio - Medical Thermometer/BEEPMed_Thermometer_Beep11_InMotionAudio_MedicalThermometer.wav'), -30)
press = trim(load(S + 'InMotionAudio - Medical Thermometer/MACHMed_Thermometer_ButtonPress_Beep03_InMotionAudio_MedicalThermometer.wav'), -30)
toy = load(S + 'Sonik Sound Library - Toy Quadcopter/AERORadio_Quadcopter, Toy, Turn On, Turn Off, Syncing, Calibrate, Beeps_KSL_KS013.wav')

def bed(x, start, t, shape):
    return x[secs(start):secs(start) + secs(t)] * env(shape, t)

def norm(x):
    return x / np.max(np.abs(x))

power, wheel, click, latch, beep, press, sweep, ham, toy = map(norm, (power, wheel, click, latch, beep, press, sweep, ham, toy))
A = [(0, 0), (.04, 1), (.25, .5), (.7, 0)]          # треск включения
# A: радио - тяжёлая кнопка, эфир всплывает и гаснет
save(level(fade(mix((power, 0), (band(bed(sweep, 2, .7, A), 250, 6000), -4, .03)), .002, .1), -20, -4), 'tablet_A_on')
save(level(fade(mix((wheel[:secs(.35)], 0), (band(bed(sweep, 5, .3, [(0, 0), (.02, 1), (.3, 0)]), 400, 7000), -6)), .002, .08), -21, -4), 'tablet_A_switch')
# B: монитор охраны - щелчок реле и густой шум
save(level(fade(mix((latch, 0), (band(bed(ham, 3, .7, A), 150, 8000), -3, .02)), .002, .1), -20, -4), 'tablet_B_on')
save(level(fade(mix((click, 0), (band(bed(ham, 7, .28, [(0, 0), (.015, 1), (.28, 0)]), 500, 9000), -3)), .001, .06), -21, -4), 'tablet_B_switch')
save(level(loop(band(ham[secs(1):secs(15)], 120, 9000), 1.0), -26, -8), 'tablet_static')
# писк: три прибора, по три сигнала подряд, как услышит игрок
def thrice(x, gap):
    return mix(*[(x, 0, i * gap) for i in range(3)])
low = speed(beep, .72)
save(level(fade(thrice(beep, .25)), -20, -5), 'beep_1_thermo')
save(level(fade(thrice(mix((low, 0), (click, -10)), .25)), -20, -5), 'beep_2_low')
e = follow(band(toy, 1500, 9000), 20); hot = e > e.max() * .5
i = int(np.argmax(hot)); j = i + int(np.argmin(hot[i:]))
print('писк коптера', i / SR, (j - i) / SR)
one = fade(band(toy[max(0, i - secs(.01)):i + min(max(j - i, secs(.05)), secs(.16))], 500), .003, .02)
save(level(fade(thrice(one, .25)), -20, -5), 'beep_3_toy')
