# BolsTech｜無垠科技網路

Minecraft **Fabric 26.3** server-side technology mod powered by Polymer. Adds item logistics, energy networks and wireless redstone for vanilla clients.

## Requirements
- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1+
- Fabric API 0.167.0+26.3
- Polymer bundled 0.18.7+26.3 (server dependency)
- Java 25
- Gradle Wrapper 9.8.2

## Server-only client compatibility
BolsTech is now marked as a **server-only** mod. Players do not need BolsTech or Polymer installed on their client to join a server running this build.

Polymer maps the seven custom device blocks and their block items to vanilla client-side states/items. Machine BlockEntity data and all logistics, energy, and wireless-redstone logic remain on the server. The current mapping uses vanilla carrier appearances; custom resource-pack textures and more polished visual mappings are planned separately.

## Devices
| Device | Function |
| --- | --- |
| Item Pipe | Connects containers and distributes items from input containers to output containers |
| Energy Cable | Connects generators, batteries and powered devices |
| Coal Generator | Coal/charcoal fuel; produces 12 EU per tick |
| Energy Battery | Stores up to 1,000,000 EU |
| Tech Lamp | Uses 1 EU/t and emits light when powered |
| Wireless Transmitter | Sends a continuous channel signal when enabled |
| Wireless Receiver | Receives same-channel signal and outputs redstone |

## Logistics
- Empty-hand right-click rotates pipe role: AUTO → INPUT → OUTPUT.
- Sneak + held item right-click sets item filter; sneak + empty-hand clears it.
- AUTO keeps legacy coordinate-first input behavior when no explicit roles are configured.
- Once INPUT/OUTPUT roles are configured, the network requires at least one of each.
- Network cap: 128 pipes / 64 adjacent containers. Exceeding the cap pauses the full transfer scan.
- Transfers share network cooldown and rotate destination selection for fair distribution.

## Energy
- Right-click generator with coal or charcoal to add fuel.
- Connect generator, battery and lamp using energy cables.
- Battery capacity is 1,000,000 EU; lamp capacity 400 EU and consumption 1 EU/t.
- Energy networks are capped at 256 cables; oversized networks pause rather than partially transfer.

## Wireless redstone
- Right-click transmitter to toggle; sneak-right-click to cycle main/alpha/beta/gamma.
- Receiver cycles channels with sneak-right-click and emits strength 15 when active.

## Build
Use Java 25:
- Windows: `gradlew.bat build`
- Linux/macOS: `./gradlew build`

Output JAR: `build/libs/`.

## Status
Version **0.1.0-alpha.9** begins the Polymer server-only conversion. CI compilation and dedicated-server/vanilla-client gameplay verification are still required before considering this release fully tested.
