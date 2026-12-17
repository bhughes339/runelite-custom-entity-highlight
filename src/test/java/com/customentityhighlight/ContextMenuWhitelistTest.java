package com.customentityhighlight;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ContextMenuWhitelistTest
{
	private static HighlightGroup objectGroup(String name)
	{
		HighlightGroup group = new HighlightGroup();
		group.setName(name);
		return group;
	}

	private static HighlightGroup itemGroup(String name)
	{
		HighlightGroup group = HighlightGroup.newItemGroup();
		group.setName(name);
		return group;
	}

	@Test
	public void emptyWhitelistAllowsEverything()
	{
		for (String text : new String[]{null, "", " ,\n , "})
		{
			ContextMenuWhitelist whitelist = new ContextMenuWhitelist(text);
			assertTrue(whitelist.allows(objectGroup("Banks")));
			assertTrue(whitelist.allows(itemGroup("Herbs")));
		}
	}

	@Test
	public void matchesNamesInAnyCase()
	{
		ContextMenuWhitelist whitelist = new ContextMenuWhitelist(" banks ,Herbs\nslayer task");
		assertTrue(whitelist.allows(objectGroup("Banks")));
		assertTrue(whitelist.allows(itemGroup("HERBS")));
		assertTrue(whitelist.allows(objectGroup("Slayer task")));
		assertFalse(whitelist.allows(objectGroup("Bank")));
		assertFalse(whitelist.allows(itemGroup("Runes")));
	}

	@Test
	public void prefixesRestrictTheType()
	{
		ContextMenuWhitelist whitelist = new ContextMenuWhitelist("object:Banks, Item: Herbs");
		assertTrue(whitelist.allows(objectGroup("Banks")));
		assertFalse(whitelist.allows(itemGroup("Banks")));
		assertTrue(whitelist.allows(itemGroup("Herbs")));
		assertFalse(whitelist.allows(objectGroup("Herbs")));
	}
}
