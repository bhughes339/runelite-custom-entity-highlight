package com.customentityhighlight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Which price an item's price filter uses.
 */
@Getter
@RequiredArgsConstructor
public enum PriceSource
{
	// The Grand Exchange price
	GE("GE"),
	// The high alchemy value
	HA("HA"),
	// Whichever of the two is higher
	HIGHEST("Highest");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}
