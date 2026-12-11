package io.quarkiverse.jackson.jq.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import tools.jackson.databind.ObjectMapper;

@QuarkusTest
class JacksonJqParseTest {

    @Test
    public void basicParseTest() {
        final ObjectMapper objectMapper = new ObjectMapper();
        final Document doc = new Document();
        // join this array
        doc.setDocument(objectMapper.readTree("[\"1\", 2, 3, 4, 5, \"6\"]"));
        doc.setExpression("join(\"-\")");

        given().when()
                .contentType(ContentType.JSON)
                .body(objectMapper.writeValueAsString(doc))
                .post("/jq/parse")
                .then()
                .statusCode(200)
                .body(is("[\"1-2-3-4-5-6\"]"));
    }

    /**
     * The injected Environment admits variables defined by the expression itself.
     */
    @Test
    public void expressionDefinedVariablesTest() {
        final ObjectMapper objectMapper = new ObjectMapper();
        final Document doc = new Document();
        doc.setDocument(objectMapper.readTree("{\"items\":[{\"amount\":1},{\"amount\":2}],\"discount\":10}"));
        doc.setExpression(". as $order | reduce $order.items[] as $item (0; . + $item.amount) - $order.discount");

        given().when()
                .contentType(ContentType.JSON)
                .body(objectMapper.writeValueAsString(doc))
                .post("/jq/parse")
                .then()
                .statusCode(200)
                .body(is("[-7]"));
    }

    // see https://github.com/quarkiverse/quarkus-jackson-jq/issues/14
    @Test
    public void sortByTest() {
        final ObjectMapper objectMapper = new ObjectMapper();
        final Document doc = new Document();
        // join this array
        doc.setDocument(objectMapper.readTree("{\n"
                + "   \"number\":[\n"
                + "      {\n"
                + "         \"age\":12\n"
                + "      },\n"
                + "      {\n"
                + "         \"age\":10\n"
                + "      },\n"
                + "      {\n"
                + "         \"age\":2\n"
                + "      }\n"
                + "   ]\n"
                + "}"));
        doc.setExpression(".number|sort_by(.age)");

        given().when()
                .contentType(ContentType.JSON)
                .body(objectMapper.writeValueAsString(doc))
                .post("/jq/parse")
                .then()
                .statusCode(200)
                .body(is("[[{\"age\":2},{\"age\":10},{\"age\":12}]]"));
    }

    @Test
    void verifyCustomizersAndReturnUppercasedTag() {
        String rawTagValue = "quarkusJacksonJq";

        given()
                .contentType(ContentType.JSON)
                .accept(ContentType.JSON)
                .body(rawTagValue)
                .when()
                .post("/jq/verify-customizers")
                .then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].rawValueNormalized", equalTo("QUARKUSJACKSONJQ"));
    }
}
