package com.customentityhighlight;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * A value of the labelled entity that a custom label can show by writing its key in braces, e.g. {level}.
 */
@Getter
@RequiredArgsConstructor
enum LabelVariable
{
	NAME("name"),
	LEVEL("level"),
	INDEX("index"),
	HEALTH("hp"),
	HEALTH_PERCENT("hp%"),
	SIZE("size");

	private static final Map<String, LabelVariable> BY_KEY = new HashMap<>();

	static
	{
		for (LabelVariable variable : values())
		{
			BY_KEY.put(variable.key, variable);
		}
	}

	private final String key;

	/**
	 * Returns the variable with the given key, ignoring case, or null if there is none.
	 */
	static LabelVariable fromKey(String key)
	{
		return BY_KEY.get(key.toLowerCase(Locale.ROOT));
	}
}
