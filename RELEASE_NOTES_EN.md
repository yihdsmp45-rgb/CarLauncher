# Car Home Release Notes

[한국어](RELEASE_NOTES.md)

Changes by version for Car Home (차량 홈), a replacement for the stock home screen, used on a 2023 Kia Sportage NQ5 Hybrid (Gen5W). Newest version first.
For instructions, see the [quick manual](home/차량홈_매뉴얼.pdf) (Korean). The app itself is in Korean; button names below are translated.

> **1.22 has not been checked in a real car yet.** Turning off the passenger seat (1.19) and the low tire pressure display (1.21) have also not been seen working in real use. All of them have been checked in an emulator.

## 1.22 (2027-01-02)

**New**
- Shows a strip at the top of the Android Auto and Apple CarPlay screens, with fuel economy for the current trip, the battery level (fuel level if not a hybrid), the drive mode and a "Car Home" button.
- When the stock navigation reports a speed camera, the strip shows the speed limit and the remaining distance, or your average speed in an average speed zone. If a tire is low, it shows which one.
- Drag the strip left or right to move it. It is hidden while the rear camera is on. Turn it off in the Widget tab of SETUP.

**Fixed**
- The ⌂ button in the stock navigation did not return to Car Home while Android Auto or CarPlay was connected.

**Good to know**
- We have not been able to read the drive mode in this car yet. If it cannot be read, it is left out of the strip.
- The average speed zone display is based on information from another car model.

## 1.21 (2027-01-02)

**New**
- When the car reports low tire pressure, the affected wheel is shown in red. It appears below the speedometer and on the tire pressure screen, and a message also appears over the map the first time.

**Check log**
- The log now also records the drive mode, the app in front, the rear camera state, speed camera alerts from the stock navigation, and the fuel consumption rate. These are for a widget planned for a later version and for the fuel economy calculation. From the navigation alerts, only numbers and signal names are kept, never road names or locations.

**Good to know**
- We have no log from an actual low-pressure event, so the wheel order is based on information from another car model.

## 1.20 (2027-01-02)

- The Radio button now turns the radio on without leaving Car Home. Once it is on, pressing the button again opens the stock radio screen.
- The manual now covers the Radio button and how to get back to Car Home.

## 1.19 (2027-01-02)

- If the front passenger seat belt stays unbuckled for 1 minute, the passenger seat heating and ventilation are turned off along with the switch to Driver Only.
- Fuel economy for the current trip read higher than the instrument cluster. The gap is now smaller, because an estimate of the fuel the engine uses while stopped is added.
- Added a quick manual (PDF).

## 1.18 (released together with 1.19)

- Automatic Driver Only: turns Driver Only off when the front passenger buckles up, and on when the belt stays unbuckled for 1 minute. Turn it on in the Climate tab of SETUP; it is off by default.
- While Driver Only is on, "Driver only" is shown in place of the passenger temperature.
- Renamed buttons to "SETUP", "Rear window (side mirror) defroster" and "Android Auto & Apple CarPlay".

## 1.17 (2026-12-31)

- The auto warmer now turns on the front passenger seat when that belt is buckled, even if the passenger gets in after the car is started.
- Fuel economy for the current trip updates more often and now includes distance driven on electric power alone.
- Fixed the Off button in the auto warmer message not working after 10 minutes.

## 1.16 (2026-12-31)

- Auto warmer: when the car is started, turns on seat heating or ventilation and steering wheel heating to suit the outside temperature. Off by default.

## 1.15 (2026-12-31)

- Added an energy flow screen (hybrids only).
- Shows open doors, windows, trunk and hood.
- Switches to Car Home sooner after the car is started, and vehicle values update faster.

## 1.14 (2026-12-31)

- The center card shows the stock navigation map. It can be set to show only song information instead.
- While listening to the radio, the Previous and Next buttons change stations instead of scanning frequencies.

## 1.13 (2026-12-30)

- Switches to Car Home automatically when the car is started.
- Added a tire pressure screen.

## 1.11 (2026-12-30)

- Matched the hybrid battery bars and the fuel economy for the current trip to the instrument cluster.
- Shows driving range instead of lifetime fuel economy.
- Pressing the song information in the center opens the stock navigation.

## 1.7 (2026-12-29)

- Pressing the speedometer shows the fuel economy screen.
- One seat button now controls both heating and ventilation.
- Pressing and holding the speedometer saves a check log to a USB drive.
- Fixed an outdated speed value that kept the customization screen from opening.

## 1.0 (2026-12-29)

- First version: speed, music, climate, shortcuts, screen customization, fuel type selection, and a recovery USB that restores the stock home screen.
