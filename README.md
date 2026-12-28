# CitySwag

Players paint clothing in game and wear it. Hats, shirts, pants and boots.

## Requirements
Paper 26.2+, Java 25, and Nexo (to deliver the textures).

## Commands
| Command | Permission |
| --- | --- |
| `/swag template <hat\|shirt\|pants\|boots>` | `cityswag.command.design` |
| `/swag make <name>` | `cityswag.command.design` |
| `/swag designs [designer]` | `cityswag.command.copy` |
| `/swag staff [designer]` | `cityswag.command.staff` |
| `/swag reload` | `cityswag.command.reload` |

`/swag template` puts a canvas and a palette in front of the player, visible only to them. Hold right-click to paint.
Unfinished paintings are saved when the canvas closes.

Designs are approved as soon as they are registered. Removing one turns existing items into plain leather.

## Build
```bash
mvn package
```
