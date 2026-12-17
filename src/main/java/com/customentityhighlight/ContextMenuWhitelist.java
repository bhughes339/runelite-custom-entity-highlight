package com.customentityhighlight;

import com.google.common.base.Strings;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Which highlights the shift-right-click menu lists, parsed from the Context Menu Whitelist setting: highlight
 * names separated by commas or new lines, in any case. A name prefixed with "object:" or "item:" only allows the
 * highlight of that type. An empty whitelist allows every highlight.
 */
class ContextMenuWhitelist
{
	private static final String OBJECT_PREFIX = "object:";
	private static final String ITEM_PREFIX = "item:";

	// Lowercase names allowed for any type, and for each type alone
	private final Set<String> anyType = new HashSet<>();
	private final Set<String> objectOnly = new HashSet<>();
	private final Set<String> itemOnly = new HashSet<>();

	ContextMenuWhitelist(String text)
	{
		for (String part : Strings.nullToEmpty(text).split("[,\\n]"))
		{
			String entry = part.trim().toLowerCase(Locale.ROOT);
			if (entry.startsWith(OBJECT_PREFIX))
			{
				add(objectOnly, entry.substring(OBJECT_PREFIX.length()));
			}
			else if (entry.startsWith(ITEM_PREFIX))
			{
				add(itemOnly, entry.substring(ITEM_PREFIX.length()));
			}
			else
			{
				add(anyType, entry);
			}
		}
	}

	private static void add(Set<String> names, String name)
	{
		name = name.trim();
		if (!name.isEmpty())
		{
			names.add(name);
		}
	}

	boolean isEmpty()
	{
		return anyType.isEmpty() && objectOnly.isEmpty() && itemOnly.isEmpty();
	}

	boolean allows(HighlightGroup group)
	{
		if (isEmpty())
		{
			return true;
		}

		String name = Strings.nullToEmpty(group.getName()).trim().toLowerCase(Locale.ROOT);
		return anyType.contains(name) || (group.isItemHighlight() ? itemOnly : objectOnly).contains(name);
	}
}
