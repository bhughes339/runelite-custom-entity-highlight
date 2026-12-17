package com.customentityhighlight;

import com.google.common.base.Strings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.Value;
import net.runelite.client.util.Text;

/**
 * The parsed entries of a {@link HighlightGroup}. Equal matchers match exactly the same entities.
 */
@Value
class GroupMatcher
{
	// Unnamed definitions are named "null" in the cache
	private static final String NULL_NAME = "null";

	// Either a regex in slashes, which may contain commas, or anything up to the next comma or newline
	private static final Pattern ENTRY = Pattern.compile("\\s*(-?\\s*/.*?/)\\s*(?:[,\\n]|$)|([^,\\n]*)[,\\n]?");

	// Prefix for entries that stop an entity from matching
	private static final String EXCLUDE_PREFIX = "-";

	// A reference in a custom label to a group of the match, e.g. $1
	private static final Pattern LABEL_REFERENCE = Pattern.compile("\\$(\\d)");
	// A reference in a custom label to a group of the match, e.g. $1, or to a variable, e.g. {level}
	private static final Pattern LABEL_TOKEN = Pattern.compile("\\$(\\d)|\\{([^{}]+)}");

	List<String> options;
	List<String> names;
	// Whether to skip entities that can't be interacted with
	boolean interactableOnly;
	// Whether the group matches items rather than NPCs and objects
	boolean itemHighlight;

	// Patterns in entry order, compiled from the entries above so equal entries always give equal patterns
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	List<Pattern> optionPatterns;
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	List<Pattern> namePatterns;
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	List<Pattern> excludedOptionPatterns;
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	List<Pattern> excludedNamePatterns;

	static GroupMatcher of(HighlightGroup group)
	{
		List<String> options = splitEntries(group.getMenuOptions());
		List<String> names = splitEntries(group.getEntityNames());
		return new GroupMatcher(options, names, group.isInteractableOnly(), group.isItemHighlight(), compileAll(options, false),
			compileAll(names, false), compileAll(options, true), compileAll(names, true));
	}

	/**
	 * Splits a list of option or name entries separated by commas or newlines. Commas inside a regex entry don't split it.
	 */
	static List<String> splitEntries(String text)
	{
		List<String> entries = new ArrayList<>();
		Matcher matcher = ENTRY.matcher(Strings.nullToEmpty(text));
		while (matcher.find())
		{
			String entry = matcher.group(1) != null ? matcher.group(1) : matcher.group(2).trim();
			if (!entry.isEmpty())
			{
				entries.add(entry);
			}
		}
		return entries;
	}

	/**
	 * Returns an entry that matches exactly this name. Names that would otherwise be read as a list, wildcard,
	 * exclusion or regex are written as a regex with every symbol escaped.
	 */
	static String literalEntry(String name)
	{
		String entry = name.trim();
		boolean special = entry.contains(",") || entry.contains("\n") || entry.contains("*")
			|| isExclusion(entry) || isRegex(entry);
		if (!special)
		{
			return entry;
		}

		// Escaping every symbol also means no / inside is followed by a comma, which would end the regex early
		StringBuilder regex = new StringBuilder("/");
		for (char c : entry.toCharArray())
		{
			if (!Character.isLetterOrDigit(c) && c != ' ')
			{
				regex.append('\\');
			}
			regex.append(c);
		}
		return regex.append('/').toString();
	}

	/**
	 * Whether the entry list has this entry, in any case.
	 */
	static boolean hasEntry(String text, String entry)
	{
		for (String e : splitEntries(text))
		{
			if (e.equalsIgnoreCase(entry))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns the entry list with the entry added on a new line, or unchanged if it already has that entry.
	 */
	static String addEntry(String text, String entry)
	{
		String existing = Strings.nullToEmpty(text);
		if (hasEntry(existing, entry))
		{
			return existing;
		}

		String trimmed = trimTrailingSeparators(existing);
		return trimmed.isEmpty() ? entry : trimmed + "\n" + entry;
	}

	/**
	 * Returns the entry list without every copy of the entry, in any case. The other entries keep their layout.
	 */
	static String removeEntry(String text, String entry)
	{
		String existing = Strings.nullToEmpty(text);
		StringBuilder result = new StringBuilder();
		int last = 0;
		Matcher matcher = ENTRY.matcher(existing);
		while (matcher.find())
		{
			String found = matcher.group(1) != null ? matcher.group(1) : matcher.group(2).trim();
			if (found.equalsIgnoreCase(entry))
			{
				// The match runs through the separator after the entry, so the rest of its line stays as it was
				result.append(existing, last, matcher.start());
				last = matcher.end();
			}
		}
		if (last == 0)
		{
			return existing;
		}
		result.append(existing, last, existing.length());
		// Removing the first entry leaves the space after its comma
		return trimTrailingSeparators(result.toString()).replaceAll("^[\\s,]+", "");
	}

	private static String trimTrailingSeparators(String text)
	{
		return text.replaceAll("[\\s,]+$", "");
	}

	/**
	 * Returns a message for each regex entry in the text that doesn't compile.
	 */
	static List<String> invalidEntries(String text)
	{
		List<String> errors = new ArrayList<>();
		for (String entry : splitEntries(text))
		{
			try
			{
				compile(entry);
			}
			catch (PatternSyntaxException e)
			{
				errors.add(entry + ": " + e.getDescription());
			}
		}
		return errors;
	}

	/**
	 * Compiles the entries that are, or aren't, exclusions.
	 */
	private static List<Pattern> compileAll(List<String> entries, boolean excluded)
	{
		List<Pattern> patterns = new ArrayList<>();
		for (String entry : entries)
		{
			if (isExclusion(entry) != excluded)
			{
				continue;
			}

			try
			{
				patterns.add(compile(entry));
			}
			catch (PatternSyntaxException e)
			{
				// Ignore invalid regexes; the panel points them out
			}
		}
		return patterns;
	}

	/**
	 * Whether the entry starts with a hyphen, so entities it matches are never highlighted. A lone hyphen is literal.
	 */
	private static boolean isExclusion(String entry)
	{
		return entry.length() > 1 && entry.startsWith(EXCLUDE_PREFIX);
	}

	private static boolean isRegex(String entry)
	{
		return entry.length() > 2 && entry.startsWith("/") && entry.endsWith("/");
	}

	/**
	 * Compiles an entry, without any exclusion prefix, into a case-insensitive pattern that must match the whole text.
	 * Entries in slashes are regexes; otherwise * matches any text and everything else is literal.
	 */
	private static Pattern compile(String entry)
	{
		if (isExclusion(entry))
		{
			entry = entry.substring(EXCLUDE_PREFIX.length()).trim();
		}

		if (isRegex(entry))
		{
			return Pattern.compile(entry.substring(1, entry.length() - 1), Pattern.CASE_INSENSITIVE);
		}

		StringBuilder regex = new StringBuilder();
		String[] parts = entry.split("\\*", -1);
		for (int i = 0; i < parts.length; i++)
		{
			if (i > 0)
			{
				regex.append(".*");
			}
			if (!parts[i].isEmpty())
			{
				regex.append(Pattern.quote(parts[i]));
			}
		}
		return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
	}

	boolean isEmpty()
	{
		return options.isEmpty() && names.isEmpty();
	}

	/**
	 * Whether a definition with this name and menu actions matches any of the entries and none of the exclusions,
	 * ignoring interactability.
	 */
	boolean matches(String name, String[] actions)
	{
		return matchedText(name, actions) != null;
	}

	/**
	 * Whether a definition matches any of the entries and, if the group is limited to interactable entities, is one.
	 * An entity is interactable if the game lets it be clicked and it has an option other than Examine, which
	 * definitions don't list.
	 */
	boolean matches(String name, String[] actions, boolean clickable)
	{
		if (interactableOnly && !(clickable && hasAction(actions)))
		{
			return false;
		}
		return matches(name, actions);
	}

	private static boolean hasAction(String[] actions)
	{
		if (actions != null)
		{
			for (String action : actions)
			{
				if (action != null && !Text.removeTags(action).trim().isEmpty())
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Returns the action matched by the first option entry that matches one of them, or else the name if a name
	 * entry matches it, as the game writes it without tags. Null if nothing matches or any exclusion entry matches.
	 */
	String matchedText(String name, String[] actions)
	{
		MatchResult match = match(name, actions);
		return match != null ? match.group() : null;
	}

	/**
	 * Returns the match behind {@link #matchedText}, including what a regex entry's groups captured.
	 */
	MatchResult match(String name, String[] actions)
	{
		List<String> actionTexts = actionTexts(actions);
		List<String> nameTexts = nameTexts(name);
		if (firstMatch(excludedOptionPatterns, actionTexts) != null || firstMatch(excludedNamePatterns, nameTexts) != null)
		{
			return null;
		}

		MatchResult action = firstMatch(optionPatterns, actionTexts);
		return action != null ? action : firstMatch(namePatterns, nameTexts);
	}

	/**
	 * Whether a custom label refers to any groups of the match.
	 */
	static boolean hasLabelReferences(String label)
	{
		return LABEL_REFERENCE.matcher(label).find();
	}

	/**
	 * Whether a custom label refers to any {@link LabelVariable}s.
	 */
	static boolean hasLabelVariables(String label)
	{
		Matcher token = LABEL_TOKEN.matcher(label);
		while (token.find())
		{
			if (token.group(2) != null && LabelVariable.fromKey(token.group(2)) != null)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Replaces each $0 to $9 in a custom label with the text that group of the match captured, or nothing if it
	 * captured nothing. $0 is the whole matched text. References to groups the entry doesn't have, or any when there
	 * is no match, are left as written. Each variable, e.g. {level}, is replaced with its value from the given
	 * function, which may be null or empty when the entity has no such value; unknown variables are left as written.
	 */
	static String expandLabel(String label, MatchResult match, Function<LabelVariable, String> variables)
	{
		StringBuilder result = new StringBuilder();
		int last = 0;
		Matcher token = LABEL_TOKEN.matcher(label);
		while (token.find())
		{
			String value;
			if (token.group(1) != null)
			{
				int group = token.group(1).charAt(0) - '0';
				if (match == null || group > match.groupCount())
				{
					continue;
				}
				value = match.group(group);
			}
			else
			{
				LabelVariable variable = LabelVariable.fromKey(token.group(2));
				if (variable == null)
				{
					continue;
				}
				value = variables.apply(variable);
			}

			result.append(label, last, token.start());
			result.append(Strings.nullToEmpty(value));
			last = token.end();
		}
		result.append(label, last, label.length());
		return result.toString();
	}

	/**
	 * Returns the index of the option matched by the first option entry that matches any of them, or -1 if none
	 * match. Null options are skipped, and when one entry matches several options the earliest wins.
	 */
	int firstMatchingOption(String[] options)
	{
		for (Pattern pattern : optionPatterns)
		{
			for (int i = 0; i < options.length; i++)
			{
				if (options[i] != null && pattern.matcher(Text.removeTags(options[i])).matches())
				{
					return i;
				}
			}
		}
		return -1;
	}

	private static List<String> actionTexts(String[] actions)
	{
		if (actions == null)
		{
			return Collections.emptyList();
		}

		List<String> texts = new ArrayList<>(actions.length);
		for (String action : actions)
		{
			if (action != null)
			{
				texts.add(Text.removeTags(action));
			}
		}
		return texts;
	}

	private static List<String> nameTexts(String name)
	{
		if (name == null)
		{
			return Collections.emptyList();
		}

		String text = Text.removeTags(name);
		return NULL_NAME.equals(text) ? Collections.emptyList() : Collections.singletonList(text);
	}

	/**
	 * Returns the match of the first pattern that matches any of the texts, or null if none match.
	 */
	private static MatchResult firstMatch(List<Pattern> patterns, List<String> texts)
	{
		for (Pattern pattern : patterns)
		{
			for (String text : texts)
			{
				Matcher matcher = pattern.matcher(text);
				if (matcher.matches())
				{
					return matcher.toMatchResult();
				}
			}
		}
		return null;
	}
}
