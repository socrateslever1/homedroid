package dev.homedroid

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class DashboardLocaleCoreTest {
    @Test fun replacesOnlyReviewedSourceFragmentsInBody() {
        val html = "<html lang=\"en\"><head><title>Save</title></head><body><button data-act=\"save\">Save</button><script>const key='Save';</script></body></html>"
        val pairs = JSONArray().put(JSONArray().put(">Save<").put(">Salvar<"))
        val catalogue = JSONObject().put("schema", 1).put("patches", pairs).toString()
        val pt = DashboardLocaleCore.portuguese(html, catalogue)
        assertTrue(pt.contains("<html lang=\"pt-BR\">"))
        assertTrue(pt.contains("<title>Save</title>"))
        assertTrue(pt.contains("data-act=\"save\">Salvar</button>"))
        assertTrue(pt.contains("const key='Save'"))
    }
    @Test fun rejectsDuplicateFragments() {
        val pairs = JSONArray().put(JSONArray().put(">Save<").put(">Salvar<")).put(JSONArray().put(">Save<").put(">Guardar<"))
        val catalogue = JSONObject().put("schema", 1).put("patches", pairs).toString()
        assertThrows(IllegalArgumentException::class.java) { DashboardLocaleCore.portuguese("<html lang=\"en\"><body>Save</body>", catalogue) }
    }
}
