package com.customentityhighlight;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(CustomEntityHighlightConfig.GROUP)
public interface CustomEntityHighlightConfig extends Config
{
	String GROUP = "customentityhighlight";
	String GROUPS_KEY = "groups";

	/**
	 * JSON list of {@link HighlightGroup}s, edited through the plugin's side panel.
	 */
	@ConfigItem(
		keyName = GROUPS_KEY,
		name = "Highlights",
		description = "Highlights, edited in the Custom Entity Highlight side panel",
		hidden = true
	)
	default String groups()
	{
		return "";
	}

	@ConfigItem(
		keyName = "contextMenuWhitelist",
		name = "Context Menu Whitelist",
		description = "Highlights to list in the shift-right-click menu, by name, separated by commas or new lines. "
			+ "Start a name with object: or item: to only list the highlight of that type, e.g. item:Herbs. "
			+ "Leave blank to list every highlight.",
		position = 0
	)
	default String contextMenuWhitelist()
	{
		return "";
	}
}
