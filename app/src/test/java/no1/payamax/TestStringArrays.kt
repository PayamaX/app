package no1.payamax

import no1.payamax.utils.AppLanguage
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The app's real string arrays, which unit tests can't read through Android. */
object TestStringArrays {
    private val byLanguage = mapOf(
        AppLanguage.PERSIAN to read("src/main/res/values/strings.xml"),
        AppLanguage.ENGLISH to read("src/main/res/values-en/strings.xml"),
    )

    private val nameById = R.array::class.java.fields.associate { it.getInt(null) to it.name }

    fun of(language: AppLanguage): (Int) -> Array<String> =
        { id -> byLanguage.getValue(language).getValue(nameById.getValue(id)) }

    private fun read(path: String): Map<String, Array<String>> =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
            .getElementsByTagName("string-array").elements()
            .associate { array ->
                array.getAttribute("name") to array.getElementsByTagName("item").elements().map { it.textContent }.toTypedArray()
            }

    private fun NodeList.elements(): List<Element> = (0 until length).map { item(it) as Element }
}
