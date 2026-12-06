// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.ableton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;


/**
 * Helper functions to navigate the XML document of an Ableton Live set. Most values in a Live set
 * are stored in a 'Value' attribute of an element, e.g. &lt;Tempo&gt;&lt;Manual Value="120"
 * /&gt;&lt;/Tempo&gt;.
 *
 * @author Jürgen Moßgraber
 */
public final class AbletonXml
{
    /**
     * Private constructor since this is a utility class.
     */
    private AbletonXml ()
    {
        // Intentionally empty
    }


    /**
     * Get all direct child elements.
     *
     * @param element The parent element, might be null
     * @return The child elements, never null
     */
    public static List<Element> children (final Element element)
    {
        if (element == null)
            return Collections.emptyList ();
        final List<Element> result = new ArrayList<> ();
        final NodeList nodes = element.getChildNodes ();
        for (int i = 0; i < nodes.getLength (); i++)
            if (nodes.item (i) instanceof final Element child)
                result.add (child);
        return result;
    }


    /**
     * Get all direct child elements with the given name.
     *
     * @param element The parent element, might be null
     * @param name The name of the child elements
     * @return The child elements, never null
     */
    public static List<Element> children (final Element element, final String name)
    {
        final List<Element> result = new ArrayList<> ();
        for (final Element child: children (element))
            if (name.equals (child.getTagName ()))
                result.add (child);
        return result;
    }


    /**
     * Get the first direct child element with the given name.
     *
     * @param element The parent element, might be null
     * @param name The name of the child element
     * @return The child or null if not found
     */
    public static Element child (final Element element, final String name)
    {
        if (element == null)
            return null;
        for (Node node = element.getFirstChild (); node != null; node = node.getNextSibling ())
            if (node instanceof final Element child && name.equals (child.getTagName ()))
                return child;
        return null;
    }


    /**
     * Follow a path of child elements separated by '/'.
     *
     * @param element The start element, might be null
     * @param path The path, e.g. "DeviceChain/Mixer/Volume"
     * @return The found element or null
     */
    public static Element path (final Element element, final String path)
    {
        Element current = element;
        for (final String part: path.split ("/"))
        {
            current = child (current, part);
            if (current == null)
                return null;
        }
        return current;
    }


    /**
     * Get the 'Value' attribute of the element at the given path.
     *
     * @param element The start element
     * @param path The path to the element which contains the value attribute
     * @param defaultValue The value to return if the element or attribute is not present
     * @return The value
     */
    public static String value (final Element element, final String path, final String defaultValue)
    {
        final Element valueElement = path.isEmpty () ? element : path (element, path);
        if (valueElement == null || !valueElement.hasAttribute ("Value"))
            return defaultValue;
        return valueElement.getAttribute ("Value");
    }


    /**
     * Get the 'Value' attribute of the element at the given path as a double.
     *
     * @param element The start element
     * @param path The path to the element which contains the value attribute
     * @param defaultValue The value to return if the element or attribute is not present or not a
     *            number
     * @return The value
     */
    public static double doubleValue (final Element element, final String path, final double defaultValue)
    {
        return parseDouble (value (element, path, null), defaultValue);
    }


    /**
     * Get the 'Value' attribute of the element at the given path as an integer.
     *
     * @param element The start element
     * @param path The path to the element which contains the value attribute
     * @param defaultValue The value to return if the element or attribute is not present or not a
     *            number
     * @return The value
     */
    public static int intValue (final Element element, final String path, final int defaultValue)
    {
        final String value = value (element, path, null);
        if (value == null)
            return defaultValue;
        try
        {
            return Integer.parseInt (value.trim ());
        }
        catch (final NumberFormatException _)
        {
            return defaultValue;
        }
    }


    /**
     * Get the 'Value' attribute of the element at the given path as a boolean.
     *
     * @param element The start element
     * @param path The path to the element which contains the value attribute
     * @param defaultValue The value to return if the element or attribute is not present
     * @return The value
     */
    public static boolean boolValue (final Element element, final String path, final boolean defaultValue)
    {
        final String value = value (element, path, null);
        return value == null ? defaultValue : "true".equalsIgnoreCase (value.trim ());
    }


    /**
     * Get an attribute of an element as a double.
     *
     * @param element The element
     * @param attribute The name of the attribute
     * @param defaultValue The value to return if the attribute is not present or not a number
     * @return The value
     */
    public static double doubleAttribute (final Element element, final String attribute, final double defaultValue)
    {
        return parseDouble (element.hasAttribute (attribute) ? element.getAttribute (attribute) : null, defaultValue);
    }


    /**
     * Get the 'Id' attribute of the 'AutomationTarget' child of a parameter element.
     *
     * @param parameterElement The parameter element, e.g. &lt;Volume&gt;
     * @return The ID or null if not present
     */
    public static String automationTargetId (final Element parameterElement)
    {
        final Element target = child (parameterElement, "AutomationTarget");
        if (target == null || !target.hasAttribute ("Id"))
            return null;
        return target.getAttribute ("Id");
    }


    private static double parseDouble (final String value, final double defaultValue)
    {
        if (value == null || value.isBlank ())
            return defaultValue;
        try
        {
            return Double.parseDouble (value.trim ());
        }
        catch (final NumberFormatException _)
        {
            return defaultValue;
        }
    }
}
