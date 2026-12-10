package com.customentityhighlight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * How a filter compares an item's value with the number the user entered.
 */
@Getter
@RequiredArgsConstructor
public enum Comparison
{
	LESS("<"),
	LESS_OR_EQUAL("<="),
	EQUAL("=="),
	GREATER(">"),
	GREATER_OR_EQUAL(">=");

	private final String symbol;

	/**
	 * Whether the value compares this way with the target, e.g. for GREATER, whether value > target.
	 */
	boolean test(long value, long target)
	{
		switch (this)
		{
			case LESS:
				return value < target;
			case LESS_OR_EQUAL:
				return value <= target;
			case EQUAL:
				return value == target;
			case GREATER:
				return value > target;
			case GREATER_OR_EQUAL:
			default:
				return value >= target;
		}
	}

	@Override
	public String toString()
	{
		return symbol;
	}
}
