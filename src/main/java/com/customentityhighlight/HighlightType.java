package com.customentityhighlight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * What a group highlights. Chosen when the group is added and never changed.
 */
@Getter
@RequiredArgsConstructor
public enum HighlightType
{
	// NPCs and objects in the game world
	OBJECT("Object highlight"),
	// Items in the inventory and the bank
	ITEM("Item highlight");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}
