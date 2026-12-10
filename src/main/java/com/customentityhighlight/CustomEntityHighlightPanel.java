package com.customentityhighlight;

import com.google.gson.Gson;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import net.runelite.client.config.Keybind;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.ColorUtil;

/**
 * Side panel for adding, removing, reordering and editing highlight groups.
 * Holds its own copies of the groups and saves the whole list after every change.
 */
class CustomEntityHighlightPanel extends PluginPanel
{
	// Slightly lighter than the group cards, so fields and buttons stand out from them
	private static final Color CONTROL_BACKGROUND = ColorScheme.DARK_GRAY_COLOR;
	// A darker shade of RuneLite's error red, so white text on it stays readable
	private static final Color DELETE_FOREGROUND = ColorScheme.PROGRESS_ERROR_COLOR;
	// Width and height of the chevron and kebab buttons, so the narrow kebab still has a reasonable click target
	private static final int ICON_BUTTON_SIZE = 20;
	// FlatLaf client property and value for a button with no border or background until hovered
	private static final String BUTTON_TYPE = "JButton.buttonType";
	private static final String FLAT_BUTTON_TYPE = "toolBarButton";
	// RuneLite's look and feel is FlatLaf, which draws a checkbox's box from these style keys rather than its background
	private static final String CHECKBOX_STYLE = String.format("icon.background: #%1$06x; icon.selectedBackground: #%1$06x",
		CONTROL_BACKGROUND.getRGB() & 0xFFFFFF);

	private final CustomEntityHighlightPlugin plugin;
	private final ColorPickerManager colorPickerManager;
	private final Gson gson;
	private final JPanel groupsContainer = new JPanel(new DynamicGridLayout(0, 1, 0, 4));

	private List<HighlightGroup> groups;

	@Inject
	private CustomEntityHighlightPanel(CustomEntityHighlightPlugin plugin, ColorPickerManager colorPickerManager, Gson gson)
	{
		this.plugin = plugin;
		this.colorPickerManager = colorPickerManager;
		this.gson = gson;

		setLayout(new BorderLayout(0, 8));
		setBorder(new EmptyBorder(10, 10, 10, 10));

		// Header: the title, and a plus button on the right whose menu adds highlights and expands or collapses them all
		JPanel header = new JPanel(new BorderLayout(4, 0));
		JLabel title = new JLabel("Custom Entity Highlight");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		header.add(title, BorderLayout.CENTER);

		JPopupMenu menu = new JPopupMenu();

		JMenuItem addItem = new JMenuItem("Add highlight");
		addItem.addActionListener(e ->
		{
			groups.add(new HighlightGroup());
			save();
			rebuild();
		});
		menu.add(addItem);

		JMenuItem importItem = new JMenuItem("Import highlight");
		importItem.setToolTipText("Add a highlight copied with a highlight's Export option");
		importItem.addActionListener(e -> importGroup());
		menu.add(importItem);
		menu.addSeparator();

		JMenuItem expandAllItem = new JMenuItem("Expand all");
		expandAllItem.setToolTipText("Show every highlight's settings");
		expandAllItem.addActionListener(e -> setAllCollapsed(false));
		menu.add(expandAllItem);

		JMenuItem collapseAllItem = new JMenuItem("Collapse all");
		collapseAllItem.setToolTipText("Hide every highlight's settings");
		collapseAllItem.addActionListener(e -> setAllCollapsed(true));
		menu.add(collapseAllItem);

		JButton addButton = iconButton(new PlusIcon());
		addButton.setToolTipText("Add or import a highlight, or expand or collapse them all");
		// Right-aligned under the button, so the menu doesn't run off the panel's right edge
		addButton.addActionListener(e -> menu.show(addButton,
			addButton.getWidth() - menu.getPreferredSize().width, addButton.getHeight()));
		header.add(addButton, BorderLayout.EAST);

		add(header, BorderLayout.NORTH);
		add(groupsContainer, BorderLayout.CENTER);

		rebuild();
	}

	/**
	 * Reloads the groups from config and recreates every group card.
	 */
	void rebuild()
	{
		groups = plugin.readSavedGroups();
		groupsContainer.removeAll();
		for (int i = 0; i < groups.size(); i++)
		{
			groupsContainer.add(createGroupPanel(groups.get(i), i));
		}
		groupsContainer.revalidate();
		groupsContainer.repaint();
	}

	private void save()
	{
		plugin.saveGroups(groups);
	}

	private void setAllCollapsed(boolean collapsed)
	{
		for (HighlightGroup group : groups)
		{
			group.setCollapsed(collapsed);
		}
		save();
		rebuild();
	}

	/**
	 * Returns the toggle keybind that the key event presses, or null if no group's does.
	 */
	Keybind findToggleKeybind(KeyEvent e)
	{
		for (HighlightGroup group : groups)
		{
			Keybind keybind = group.getToggleKeybind();
			if (keybind.matches(e))
			{
				return keybind;
			}
		}
		return null;
	}

	/**
	 * Turns every group with this toggle keybind on or off. Each group flips separately, so groups sharing a keybind
	 * can swap with each other.
	 */
	void toggleGroups(Keybind keybind)
	{
		for (HighlightGroup group : groups)
		{
			if (group.getToggleKeybind().equals(keybind))
			{
				group.setEnabled(!group.isEnabled());
			}
		}
		save();
		rebuild();
	}

	/**
	 * Adds the group on the clipboard, if it holds one exported by {@link #exportGroup}.
	 */
	private void importGroup()
	{
		String text;
		try
		{
			text = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		}
		catch (UnsupportedFlavorException | IOException | IllegalStateException e)
		{
			text = null;
		}

		HighlightGroup group = HighlightGroup.fromExportString(gson, text);
		if (group == null)
		{
			JOptionPane.showMessageDialog(this, "The clipboard doesn't contain an exported highlight.",
				"Import highlight", JOptionPane.WARNING_MESSAGE);
			return;
		}

		groups.add(group);
		save();
		rebuild();
	}

	private void exportGroup(HighlightGroup group)
	{
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(group.toExportString(gson)), null);
		JOptionPane.showMessageDialog(this, "Copied the highlight \"" + group.getName() + "\" to the clipboard. "
			+ "Use Import highlight to add it.", "Export highlight", JOptionPane.INFORMATION_MESSAGE);
	}

	private JPanel createGroupPanel(HighlightGroup group, int index)
	{
		// No vertical gap: BorderLayout leaves it below the header even while the body is hidden, which pushes a
		// collapsed card's header off center. The body's own border spaces it from the header instead.
		JPanel card = new JPanel(new BorderLayout());
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		// The header's flat buttons have space inside them, so the sides get a little more than above and below
		card.setBorder(new EmptyBorder(4, 6, 4, 6));

		// Header: collapse toggle, enabled toggle, name, and a menu to rename, export, reorder and delete.
		// The enabled toggle is in the header so it stays usable while the group is collapsed.
		JPanel header = new JPanel(new BorderLayout(2, 0));
		header.setOpaque(false);

		JButton collapse = iconButton(null);

		// Long names are cut off with "...", so the tooltip shows the whole name
		JLabel name = new JLabel(group.getName());
		name.setForeground(group.isEnabled() ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR);
		name.setToolTipText(group.getName());
		header.add(name, BorderLayout.CENTER);

		JCheckBox enabled = checkBox(null, group.isEnabled(), group::setEnabled);
		enabled.setToolTipText("Enable or disable this highlight");
		enabled.addActionListener(e -> name.setForeground(enabled.isSelected() ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR));

		JPanel headerToggles = new JPanel(new BorderLayout(2, 0));
		headerToggles.setOpaque(false);
		headerToggles.add(collapse, BorderLayout.WEST);
		headerToggles.add(enabled, BorderLayout.CENTER);
		header.add(headerToggles, BorderLayout.WEST);

		// Kebab menu
		JPopupMenu menu = new JPopupMenu();

		JMenuItem rename = new JMenuItem("Rename");
		rename.addActionListener(e ->
		{
			Object input = JOptionPane.showInputDialog(this, "Highlight name:", "Rename highlight",
				JOptionPane.PLAIN_MESSAGE, null, null, group.getName());
			// Null when cancelled; a blank name keeps the old one
			String newName = input != null ? input.toString().trim() : "";
			if (!newName.isEmpty())
			{
				group.setName(newName);
				name.setText(newName);
				name.setToolTipText(newName);
				save();
			}
		});
		menu.add(rename);

		JMenuItem export = new JMenuItem("Export");
		export.setToolTipText("Copy this highlight to the clipboard, to share or import later");
		export.addActionListener(e -> exportGroup(group));
		menu.add(export);
		menu.addSeparator();

		JMenuItem up = new JMenuItem("Move up");
		up.setToolTipText("Later highlights draw on top");
		up.setEnabled(index > 0);
		up.addActionListener(e -> moveGroup(index, index - 1));
		menu.add(up);

		JMenuItem down = new JMenuItem("Move down");
		down.setToolTipText("Later highlights draw on top");
		down.setEnabled(index < groups.size() - 1);
		down.addActionListener(e -> moveGroup(index, index + 1));
		menu.add(down);
		menu.addSeparator();

		JMenuItem delete = new JMenuItem("Delete");
		delete.setForeground(DELETE_FOREGROUND);
		delete.addActionListener(e ->
		{
			int confirm = JOptionPane.showConfirmDialog(this,
				"Delete the highlight \"" + group.getName() + "\"?", "Delete highlight", JOptionPane.YES_NO_OPTION);
			if (confirm == JOptionPane.YES_OPTION)
			{
				groups.remove(index);
				save();
				rebuild();
			}
		});
		menu.add(delete);

		JButton more = iconButton(new KebabIcon());
		more.setToolTipText("Rename, export, move or delete this highlight");
		more.addActionListener(e -> menu.show(more, 0, more.getHeight()));
		header.add(more, BorderLayout.EAST);
		card.add(header, BorderLayout.NORTH);

		// Body: matching and appearance settings
		JPanel body = new JPanel(new GridBagLayout());
		body.setOpaque(false);
		// Space from the header above, and a little extra below the last row on top of the card's padding
		body.setBorder(new EmptyBorder(4, 0, 2, 0));
		int row = 0;

		JTextArea options = entryList(group.getMenuOptions());
		onCommit(options, group::setMenuOptions);
		showInvalidEntries(options, "Right-click menu options, e.g. \"bank, collect\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude, e.g. \"-pickpocket\".");
		addRow(body, row++, "Options", scrollable(options));

		JTextArea names = entryList(group.getEntityNames());
		onCommit(names, group::setEntityNames);
		showInvalidEntries(names, "NPC or object names, e.g. \"banker, *chest\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude, e.g. \"-bank booth\".");
		addRow(body, row++, "Names", scrollable(names));

		// Each box gets its own width rather than an equal share, so "Objects" isn't cut off
		JPanel targets = new JPanel(new BorderLayout(4, 0));
		targets.setOpaque(false);
		targets.add(checkBox("NPCs", group.isHighlightNpcs(), group::setHighlightNpcs), BorderLayout.WEST);
		targets.add(checkBox("Objects", group.isHighlightObjects(), group::setHighlightObjects), BorderLayout.CENTER);
		addRow(body, row++, "Highlight", targets);

		JPanel items = new JPanel(new BorderLayout(4, 0));
		items.setOpaque(false);
		JCheckBox inventory = checkBox("Inventory", group.isHighlightInventory(), group::setHighlightInventory);
		JCheckBox bank = checkBox("Bank", group.isHighlightBank(), group::setHighlightBank);
		String itemsTip = "<html>Also highlight matching items in the inventory and the bank.<br>"
			+ "Names entries match item names, and Options entries match an item's options, e.g. Eat or Wield.<br>"
			+ "Noted items and bank placeholders match as the item itself.</html>";
		inventory.setToolTipText(itemsTip);
		bank.setToolTipText(itemsTip);
		items.add(inventory, BorderLayout.WEST);
		items.add(bank, BorderLayout.CENTER);
		addRow(body, row++, "Items", items);

		JComboBox<HighlightStyle> style = new JComboBox<>(HighlightStyle.values());
		style.setSelectedItem(group.getStyleOrDefault());
		style.setToolTipText("<html>Outline: traces the model<br>Hull: border around the model<br>"
			+ "Area: model filled in, no border<br>Clickbox: the exact area you can click<br>Tile: the tiles it stands on<br>"
			+ "True tile: an NPC's actual tiles, which its model lags behind while walking<br>"
			+ "None: no highlight, only the label if Show labels is on<br><br>"
			+ "Items: Tile and True tile draw a box around the item's slot using Width;<br>"
			+ "Outline, Hull and Clickbox outline the item; Area fills it in</html>");
		style.addActionListener(e ->
		{
			group.setStyle((HighlightStyle) style.getSelectedItem());
			save();
		});
		addRow(body, row++, "Style", style);

		addRow(body, row++, "Color", colorButton("Highlight color", group.getHighlightColorValue(),
			color -> group.setHighlightColor(color.getRGB())));
		addRow(body, row++, "Fill", colorButton("Fill color", group.getFillColorValue(),
			color -> group.setFillColor(color.getRGB())));

		// Advanced: rows hidden until expanded; they stay in the same grid so their labels line up.
		// The header mirrors the group header. Its title uses the regular font, a step up from the rows' small font.
		JPanel advancedHeader = new JPanel(new BorderLayout(2, 0));
		advancedHeader.setOpaque(false);
		JButton advancedToggle = iconButton(null);
		advancedHeader.add(advancedToggle, BorderLayout.WEST);
		JLabel advancedTitle = new JLabel("Advanced");
		advancedTitle.setFont(FontManager.getRunescapeFont());
		advancedTitle.setForeground(Color.WHITE);
		advancedHeader.add(advancedTitle, BorderLayout.CENTER);
		addWideRow(body, row++, advancedHeader);

		List<JComponent> advanced = new ArrayList<>();

		advanced.addAll(addRow(body, row++, "Width", spinner(group.getBorderWidth(), HighlightGroup.MIN_BORDER_WIDTH,
			HighlightGroup.MAX_BORDER_WIDTH, group::setBorderWidth)));
		advanced.addAll(addRow(body, row++, "Feather", spinner(group.getOutlineFeather(), 0,
			HighlightGroup.MAX_OUTLINE_FEATHER, group::setOutlineFeather)));

		JCheckBox interactable = checkBox("Interactable only", group.isInteractableOnly(), group::setInteractableOnly);
		interactable.setToolTipText("<html>Only highlight NPCs and objects you can interact with: ones that have "
			+ "a right-click<br>option other than Examine, e.g. skipping decorative bank booths and other "
			+ "players' pets.</html>");
		advanced.addAll(addRow(body, row++, "", interactable));

		JCheckBox swap = checkBox("Swap left-click", group.isSwapLeftClick(), group::setSwapLeftClick);
		swap.setToolTipText("<html>Make the option matched by the first matching Options entry the left-click "
			+ "option<br>for matched NPCs and objects. Names entries aren't used.</html>");
		advanced.addAll(addRow(body, row++, "", swap));

		advanced.addAll(addRow(body, row++, "", checkBox("Show labels", group.isShowNames(), group::setShowNames)));

		JTextField customLabel = new JTextField(group.getCustomLabel());
		customLabel.setToolTipText("<html>Text shown when Label is Custom. Leave blank to show the entity's name.<br>"
			+ "$1 to $9 show what a matching regex entry's groups captured, and $0 the whole matched text.<br>"
			+ "{name}, {level}, {index}, {hp}, {hp%} and {size} show an NPC's name, combat level, scene index,<br>"
			+ "health, health percent and size in tiles. Health shows only while its health bar does.<br>"
			+ "Objects only have {name}.</html>");
		customLabel.setEnabled(group.getLabelSourceOrDefault() == LabelSource.CUSTOM);
		onCommit(customLabel, text -> group.setCustomLabel(text.trim()));

		JComboBox<LabelSource> labelSource = new JComboBox<>(LabelSource.values());
		labelSource.setSelectedItem(group.getLabelSourceOrDefault());
		labelSource.setToolTipText("<html>Text drawn when Show labels is on<br>Name: the NPC or object name<br>"
			+ "Match: the option the first matching Options entry matched, or else the name<br>Custom: the text below</html>");
		labelSource.addActionListener(e ->
		{
			LabelSource selected = (LabelSource) labelSource.getSelectedItem();
			group.setLabelSource(selected);
			customLabel.setEnabled(selected == LabelSource.CUSTOM);
			save();
		});
		advanced.addAll(addRow(body, row++, "Label", labelSource));
		advanced.addAll(addRow(body, row++, "Text", customLabel));

		JComboBox<LabelPosition> labelPosition = new JComboBox<>(LabelPosition.values());
		labelPosition.setSelectedItem(group.getLabelPositionOrDefault());
		labelPosition.setToolTipText("Where the label is drawn: above the model, at its middle, or below it");
		labelPosition.addActionListener(e ->
		{
			group.setLabelPosition((LabelPosition) labelPosition.getSelectedItem());
			save();
		});
		advanced.addAll(addRow(body, row++, "Position", labelPosition));

		// Unchecked, labels use the highlight color and the button is only kept for when it's checked again
		ColorJButton labelColor = colorButton("Label color", group.getLabelColorValue(),
			color -> group.setLabelColor(color.getRGB()));
		labelColor.setEnabled(group.isUseLabelColor());
		JCheckBox useLabelColor = checkBox(null, group.isUseLabelColor(), selected ->
		{
			group.setUseLabelColor(selected);
			labelColor.setEnabled(selected);
		});
		String labelColorTip = "Draw labels in their own color instead of the highlight color";
		useLabelColor.setToolTipText(labelColorTip);
		labelColor.setToolTipText(labelColorTip);
		JPanel labelColorRow = new JPanel(new BorderLayout(4, 0));
		labelColorRow.setOpaque(false);
		labelColorRow.add(useLabelColor, BorderLayout.WEST);
		labelColorRow.add(labelColor, BorderLayout.CENTER);
		advanced.addAll(addRow(body, row++, "Color", labelColorRow));

		JButton toggleKey = keybindButton(group.getToggleKeybind(), group::setToggleKeybind);
		toggleKey.setToolTipText("<html>Press this in game to turn the highlight on or off.<br>Click, then press a key "
			+ "or combination, e.g. Ctrl+H. Clicking clears it.<br>Plain keys are also caught while typing in chat.</html>");
		advanced.addAll(addRow(body, row, "Toggle", toggleKey));
		card.add(body, BorderLayout.CENTER);

		Runnable showAdvanced = () ->
		{
			for (JComponent component : advanced)
			{
				component.setVisible(group.isAdvancedExpanded());
			}
			advancedToggle.setIcon(new ChevronIcon(group.isAdvancedExpanded()));
			advancedToggle.setToolTipText(group.isAdvancedExpanded() ? "Hide advanced settings" : "Show advanced settings");
		};
		showAdvanced.run();
		advancedToggle.addActionListener(e ->
		{
			group.setAdvancedExpanded(!group.isAdvancedExpanded());
			showAdvanced.run();
			groupsContainer.revalidate();
			groupsContainer.repaint();
			save();
		});

		Runnable showCollapsed = () ->
		{
			body.setVisible(!group.isCollapsed());
			collapse.setIcon(new ChevronIcon(!group.isCollapsed()));
			collapse.setToolTipText(group.isCollapsed() ? "Show this highlight's settings" : "Hide this highlight's settings");
		};
		showCollapsed.run();
		collapse.addActionListener(e ->
		{
			group.setCollapsed(!group.isCollapsed());
			showCollapsed.run();
			groupsContainer.revalidate();
			groupsContainer.repaint();
			save();
		});

		lightenControls(card);
		return card;
	}

	/**
	 * Gives the text fields, dropdowns, spinners, buttons and checkboxes in a card the lighter control background,
	 * including the parts inside dropdowns and spinners. Color buttons and flat icon buttons are left as they are.
	 */
	private static void lightenControls(Container container)
	{
		for (Component component : container.getComponents())
		{
			// Color buttons show their color, and flat buttons have no background
			if (component instanceof ColorJButton
				|| (component instanceof JComponent && FLAT_BUTTON_TYPE.equals(((JComponent) component).getClientProperty(BUTTON_TYPE))))
			{
				continue;
			}

			if (component instanceof JCheckBox)
			{
				((JCheckBox) component).putClientProperty("FlatLaf.style", CHECKBOX_STYLE);
			}
			else if (component instanceof JTextComponent || component instanceof JComboBox
				|| component instanceof JSpinner || component instanceof AbstractButton)
			{
				component.setBackground(CONTROL_BACKGROUND);
			}

			if (component instanceof Container)
			{
				lightenControls((Container) component);
			}
		}
	}

	private void moveGroup(int from, int to)
	{
		groups.add(to, groups.remove(from));
		save();
		rebuild();
	}

	/**
	 * Adds a labelled row and returns its label and component, e.g. to hide them together.
	 */
	private static List<JComponent> addRow(JPanel body, int row, String label, JComponent component)
	{
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.insets = new Insets(1, 0, 1, 0);
		c.anchor = GridBagConstraints.WEST;

		c.gridx = 0;
		c.ipadx = 6;
		JLabel jLabel = new JLabel(label);
		jLabel.setFont(FontManager.getRunescapeSmallFont());
		body.add(jLabel, c);

		c.gridx = 1;
		c.ipadx = 0;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		body.add(component, c);
		return Arrays.asList(jLabel, component);
	}

	/**
	 * Adds a row whose component spans both the label and component columns.
	 */
	private static void addWideRow(JPanel body, int row, JComponent component)
	{
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.gridx = 0;
		c.gridwidth = 2;
		c.insets = new Insets(1, 0, 1, 0);
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		body.add(component, c);
	}

	/**
	 * A three-row text area for a list of entries, where Enter starts a new line.
	 */
	private static JTextArea entryList(String text)
	{
		// One column keeps the preferred width small so the area fills the row instead of widening the panel
		JTextArea area = new JTextArea(text, 3, 1);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		return area;
	}

	private static JScrollPane scrollable(JTextArea area)
	{
		return new JScrollPane(area, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
	}

	/**
	 * Saves a text component's value when the user leaves it, or presses Enter in a single-line field.
	 */
	private void onCommit(JTextComponent field, Consumer<String> setter)
	{
		Runnable commit = () ->
		{
			setter.accept(field.getText());
			save();
		};
		if (field instanceof JTextField)
		{
			((JTextField) field).addActionListener(e -> commit.run());
		}
		field.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				commit.run();
			}
		});
	}

	/**
	 * Shows the field's text in red, with the errors as its tooltip, while it has a regex that doesn't compile.
	 * Checked now and whenever the user leaves the field.
	 */
	private static void showInvalidEntries(JTextArea field, String tooltip)
	{
		Color foreground = field.getForeground();
		Runnable check = () ->
		{
			List<String> errors = GroupMatcher.invalidEntries(field.getText());
			field.setForeground(errors.isEmpty() ? foreground : ColorScheme.PROGRESS_ERROR_COLOR);
			field.setToolTipText(errors.isEmpty() ? tooltip : "Invalid regex, ignored: " + String.join("; ", errors));
		};
		check.run();
		field.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				check.run();
			}
		});
	}

	private JCheckBox checkBox(String text, boolean selected, Consumer<Boolean> setter)
	{
		JCheckBox checkBox = new JCheckBox(text, selected);
		checkBox.setOpaque(false);
		checkBox.setFocusPainted(false);
		checkBox.addActionListener(e ->
		{
			setter.accept(checkBox.isSelected());
			save();
		});
		return checkBox;
	}

	private JSpinner spinner(int value, int min, int max, Consumer<Integer> setter)
	{
		JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, value)), min, max, 1));
		spinner.addChangeListener(e ->
		{
			setter.accept((Integer) spinner.getValue());
			save();
		});
		return spinner;
	}

	/**
	 * A button that clears the keybind when clicked, then records the next key or combination pressed while it has focus.
	 */
	private JButton keybindButton(Keybind initial, Consumer<Keybind> setter)
	{
		JButton button = new JButton(initial.toString());
		button.setFocusPainted(false);
		// Lets Tab be bound instead of moving focus
		button.setFocusTraversalKeysEnabled(false);
		Consumer<Keybind> set = keybind ->
		{
			button.setText(keybind.toString());
			setter.accept(keybind);
			save();
		};
		// A mouse listener rather than an action listener, so Space can be bound
		button.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.getButton() == MouseEvent.BUTTON1)
				{
					set.accept(Keybind.NOT_SET);
				}
			}
		});
		button.addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				set.accept(new Keybind(e));
			}
		});
		return button;
	}

	/**
	 * A square button showing only an icon, with no border or background until hovered.
	 */
	private static JButton iconButton(Icon icon)
	{
		JButton button = new JButton(icon);
		button.setFocusPainted(false);
		button.putClientProperty(BUTTON_TYPE, FLAT_BUTTON_TYPE);
		Dimension size = new Dimension(ICON_BUTTON_SIZE, ICON_BUTTON_SIZE);
		button.setPreferredSize(size);
		button.setMinimumSize(size);
		return button;
	}

	private ColorJButton colorButton(String title, Color initial, Consumer<Color> setter)
	{
		ColorJButton button = new ColorJButton(ColorUtil.colorToAlphaHexCode(initial), initial);
		button.setFocusPainted(false);
		button.addActionListener(e ->
		{
			RuneliteColorPicker picker = colorPickerManager.create(SwingUtilities.windowForComponent(this),
				button.getColor(), title, false);
			picker.setLocationRelativeTo(button);
			picker.setOnColorChange(color ->
			{
				button.setColor(color);
				button.setText(ColorUtil.colorToAlphaHexCode(color));
				setter.accept(color);
				save();
			});
			picker.setVisible(true);
		});
		return button;
	}

	/**
	 * A green plus sign with rounded ends.
	 */
	private static class PlusIcon implements Icon
	{
		private static final int SIZE = 12;
		private static final float STROKE = 2.5f;
		private static final Color COLOR = ColorScheme.PROGRESS_COMPLETE_COLOR;

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? COLOR : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.translate(x, y);

			// Inset by half the stroke, so the rounded ends stay inside the icon
			float inset = STROKE / 2;
			float middle = SIZE / 2f;
			g2.draw(new Line2D.Float(middle, inset, middle, SIZE - inset));
			g2.draw(new Line2D.Float(inset, middle, SIZE - inset, middle));
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}

	/**
	 * Three dots stacked vertically, drawn in the button's text color.
	 */
	private static class KebabIcon implements Icon
	{
		private static final int WIDTH = 3;
		private static final int HEIGHT = 11;
		private static final float DOT = 2.6f;

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? c.getForeground() : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.translate(x, y);

			float left = (WIDTH - DOT) / 2;
			float gap = (HEIGHT - 3 * DOT) / 2;
			for (int i = 0; i < 3; i++)
			{
				g2.fill(new Ellipse2D.Float(left, i * (DOT + gap), DOT, DOT));
			}
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return WIDTH;
		}

		@Override
		public int getIconHeight()
		{
			return HEIGHT;
		}
	}

	/**
	 * A chevron pointing down when expanded or right when collapsed, drawn in the button's text color.
	 * Stroked rather than filled, so it doesn't look like the reorder arrows.
	 */
	private static class ChevronIcon implements Icon
	{
		private static final int SIZE = 9;

		private final boolean expanded;

		private ChevronIcon(boolean expanded)
		{
			this.expanded = expanded;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? c.getForeground() : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.translate(x, y);

			Path2D.Float chevron = new Path2D.Float();
			if (expanded)
			{
				chevron.moveTo(1f, 2.5f);
				chevron.lineTo(4.5f, 6.5f);
				chevron.lineTo(8f, 2.5f);
			}
			else
			{
				chevron.moveTo(2.5f, 1f);
				chevron.lineTo(6.5f, 4.5f);
				chevron.lineTo(2.5f, 8f);
			}
			g2.draw(chevron);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}
}
