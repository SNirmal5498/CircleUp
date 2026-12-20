package com.circleup.expense.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExpenseBalanceSettlementControllerTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
	}

	@Test
	void supportsFullExpenseBalancesSimplifiedDebtsAndSettlementsApiFlow() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID carol = UUID.fromString("00000000-0000-0000-0000-000000000003");

		String createExpenseJson = """
				{
				  "groupId": "%s",
				  "description": "Group dinner",
				  "totalAmount": 100.00,
				  "splitType": "EQUAL",
				  "paidByUserId": "%s",
				  "expenseDate": "2026-12-20",
				  "participants": [
				    { "userId": "%s" },
				    { "userId": "%s" },
				    { "userId": "%s" }
				  ]
				}
				""".formatted(groupId, alice, alice, bob, carol);

		MvcResult createResult = mockMvc.perform(post("/api/expenses")
						.contentType(MediaType.APPLICATION_JSON)
						.content(createExpenseJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.description").value("Group dinner"))
				.andExpect(jsonPath("$.splits", hasSize(3)))
				.andReturn();

		JsonNode createdExpense = objectMapper.readTree(createResult.getResponse().getContentAsString());
		String expenseId = createdExpense.get("id").asString();

		// Group balances
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.groupId").value(groupId.toString()))
				.andExpect(jsonPath("$.totalExpenseAmount").value(100.00))
				.andExpect(jsonPath("$.netBalanceSum").value(0.00))
				.andExpect(jsonPath("$.balances", hasSize(3)))
				.andExpect(jsonPath("$.whoOwesWhom", hasSize(2)));

		// Participant balance
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, bob))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(bob.toString()))
				.andExpect(jsonPath("$.netBalance").value(-33.33))
				.andExpect(jsonPath("$.status").value("DEBTOR"))
				.andExpect(jsonPath("$.owes", hasSize(1)))
				.andExpect(jsonPath("$.owes[0].toUserId").value(alice.toString()))
				.andExpect(jsonPath("$.owes[0].amount").value(33.33));

		// Simplified debts
		mockMvc.perform(get("/api/expenses/group/{groupId}/simplified-debts", groupId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.transactionCount").value(2))
				.andExpect(jsonPath("$.totalDebtAmount").value(66.66));

		// Partial settlement by Bob -> Alice
		String partialSettlementJson = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 13.33,
				  "note": "UPI partial",
				  "idempotencyKey": "settle-1"
				}
				""".formatted(groupId, bob, alice);

		MvcResult settlementResult = mockMvc.perform(post("/api/expenses/settlements")
						.header("X-User-Id", bob.toString())
						.contentType(MediaType.APPLICATION_JSON)
						.content(partialSettlementJson))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.status").value("PARTIAL"))
				.andExpect(jsonPath("$.amount").value(13.33))
				.andExpect(jsonPath("$.recordedByUserId").value(bob.toString()))
				.andReturn();

		String settlementId = objectMapper.readTree(settlementResult.getResponse().getContentAsString())
				.get("id").asString();

		// Retrieve settlement by ID and group/user history
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", settlementId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(settlementId))
				.andExpect(jsonPath("$.note").value("UPI partial"));

		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements", groupId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)));

		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements/user/{userId}", groupId, bob))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)));

		// Updated balance for Bob reflects 13.33 partial settlement -> -20.00 remaining
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, bob))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.netBalance").value(-20.00))
				.andExpect(jsonPath("$.totalSettlementsPaid").value(13.33));

		// Update and delete expense endpoints still function as expected
		String updateExpenseJson = """
				{
				  "groupId": "%s",
				  "description": "Updated group dinner",
				  "totalAmount": 120.00,
				  "splitType": "CUSTOM",
				  "paidByUserId": "%s",
				  "expenseDate": "2026-12-20",
				  "participants": [
				    { "userId": "%s", "amount": 40.00 },
				    { "userId": "%s", "amount": 40.00 },
				    { "userId": "%s", "amount": 40.00 }
				  ]
				}
				""".formatted(groupId, alice, alice, bob, carol);

		mockMvc.perform(put("/api/expenses/{id}", expenseId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateExpenseJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value("Updated group dinner"));

		mockMvc.perform(delete("/api/expenses/{id}", expenseId))
				.andExpect(status().isNoContent());
	}

	@Test
	void returnsConsistentApiErrorsForValidationConflictForbiddenAndNotFound() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();
		UUID carol = UUID.randomUUID();

		// Invalid zero-amount settlement -> 400 VALIDATION_ERROR
		String zeroSettlement = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 0.00
				}
				""".formatted(groupId, bob, alice);

		mockMvc.perform(post("/api/expenses/settlements")
						.header("X-Request-Id", "req-err-1")
						.contentType(MediaType.APPLICATION_JSON)
						.content(zeroSettlement))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.correlationId").value("req-err-1"));

		// Create expense so Carol is an unrelated 3rd party
		String createExpenseJson = """
				{
				  "groupId": "%s",
				  "description": "Cab",
				  "totalAmount": 60.00,
				  "splitType": "EQUAL",
				  "paidByUserId": "%s",
				  "expenseDate": "2026-12-20",
				  "participants": [
				    { "userId": "%s" },
				    { "userId": "%s" }
				  ]
				}
				""".formatted(groupId, alice, alice, bob);

		mockMvc.perform(post("/api/expenses")
						.contentType(MediaType.APPLICATION_JSON)
						.content(createExpenseJson))
				.andExpect(status().isCreated());

		// 3rd party X-User-Id attempting settlement -> 403 FORBIDDEN
		String validSettlement = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 30.00
				}
				""".formatted(groupId, bob, alice);

		mockMvc.perform(post("/api/expenses/settlements")
						.header("X-User-Id", carol.toString())
						.contentType(MediaType.APPLICATION_JSON)
						.content(validSettlement))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Overpayment -> 409 CONFLICT
		String overpayment = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 50.00
				}
				""".formatted(groupId, bob, alice);

		mockMvc.perform(post("/api/expenses/settlements")
						.contentType(MediaType.APPLICATION_JSON)
						.content(overpayment))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// Missing settlement -> 404 RESOURCE_NOT_FOUND
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", UUID.randomUUID()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}
}
