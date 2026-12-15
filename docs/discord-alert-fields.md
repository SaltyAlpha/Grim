# Discord alert fields on Folia

An alert that arrives in Discord can still show `N/A` for TPS or a generic
player avatar. Neither display value indicates failed webhook delivery.

## TPS

[Folia ticks its regions independently](https://github.com/PaperMC/Folia#overview).
Grim does not expose a server-wide TPS number on Folia, so the `%tps%`
placeholder renders as `N/A`, not zero. To hide that field, remove the
`"**TPS**: %tps%"` item from `violation-content` in `discord.yml` and run
`/grim reload`. Keep the other items you want to display.

## Player avatar

The default thumbnail URL is based on the player's UUID. The image service can
return a generic skin; Grim does not choose that image. To omit the thumbnail,
add this to your current `discord.yml` and run `/grim reload`:

```yaml
embed-thumbnail-url: ""
```

This changes the embed's appearance, not its webhook destination or delivery.
