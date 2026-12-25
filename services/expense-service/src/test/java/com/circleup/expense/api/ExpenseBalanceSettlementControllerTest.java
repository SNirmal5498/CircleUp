package com.circleup.expense.api;

import com.circleup.expense.client.GroupMembershipClient;
import com.circleup.expense.client.GroupMembershipUnavailableException;
import com.circleup.expense.config.JwtProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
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

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void supportsFullExpenseBalancesSimplifiedDebtsAndSettlementsApiFlowWithJwt() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID carol = UUID.fromString("00000000-0000-0000-0000-000000000003");

		when(groupMembershipClient.isGroupMember(groupId, alice)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, bob)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, carol)).thenReturn(true);

		String aliceToken = issueJwtForUser(alice, 1L);
		String bobToken = issueJwtForUser(bob, 1L);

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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(createExpenseJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.description").value("Group dinner"))
				.andExpect(jsonPath("$.splits", hasSize(3)))
				.andReturn();

		JsonNode createdExpense = objectMapper.readTree(createResult.getResponse().getContentAsString());
		String expenseId = createdExpense.get("id").asString();

		// Group balances
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.groupId").value(groupId.toString()))
				.andExpect(jsonPath("$.totalExpenseAmount").value(100.00))
				.andExpect(jsonPath("$.netBalanceSum").value(0.00))
				.andExpect(jsonPath("$.balances", hasSize(3)))
				.andExpect(jsonPath("$.whoOwesWhom", hasSize(2)));

		// Participant balance
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, bob)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(bob.toString()))
				.andExpect(jsonPath("$.netBalance").value(-33.33))
				.andExpect(jsonPath("$.status").value("DEBTOR"))
				.andExpect(jsonPath("$.owes", hasSize(1)))
				.andExpect(jsonPath("$.owes[0].toUserId").value(alice.toString()))
				.andExpect(jsonPath("$.owes[0].amount").value(33.33));

		// Simplified debts
		mockMvc.perform(get("/api/expenses/group/{groupId}/simplified-debts", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.transactionCount").value(2))
				.andExpect(jsonPath("$.totalDebtAmount").value(66.66));

		// Partial settlement by Bob -> Alice; spoofed X-User-Id header must be ignored in favor of JWT subject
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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
						.header("X-User-Id", carol.toString())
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
		header().string(HttpHeaders.LOCATION, "/api/expenses/settlements/" + settlementId)
				.match(settlementResult);

		// Retrieve settlement by ID and group/user history
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", settlementId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(settlementId))
				.andExpect(jsonPath("$.note").value("UPI partial"));

		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)));

		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements/user/{userId}", groupId, bob)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)));

		// Updated balance for Bob reflects 13.33 partial settlement -> -20.00 remaining
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, bob)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.netBalance").value(-20.00))
				.andExpect(jsonPath("$.totalSettlementsPaid").value(13.33));

		// Update and delete expense endpoints require verified member JWT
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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateExpenseJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value("Updated group dinner"));

		mockMvc.perform(delete("/api/expenses/{id}", expenseId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
				.andExpect(status().isNoContent());
	}

	@Test
	void returnsConsistentApiErrorsForUnauthorizedValidationConflictForbiddenUnavailableAndNotFound() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();
		UUID carol = UUID.randomUUID();
		UUID outsider = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, alice)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, bob)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, carol)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, outsider)).thenReturn(false);

		String aliceToken = issueJwtForUser(alice, 1L);
		String bobToken = issueJwtForUser(bob, 1L);
		String carolToken = issueJwtForUser(carol, 1L);
		String outsiderToken = issueJwtForUser(outsider, 1L);

		// X-User-Id alone without JWT -> 401 UNAUTHORIZED
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId)
						.header("X-User-Id", alice.toString()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		// Non-member JWT -> 403 FORBIDDEN on expenses, balances, and settlements
		mockMvc.perform(get("/api/expenses/group/{groupId}", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
						.header("X-Request-Id", "req-err-1")
						.contentType(MediaType.APPLICATION_JSON)
						.content(zeroSettlement))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.correlationId").value("req-err-1"));

		// Create expense as group member Alice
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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(createExpenseJson))
				.andExpect(status().isCreated());

		// 3rd-party group member Carol attempting settlement between Bob and Alice -> 403 FORBIDDEN
		String validSettlement = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 30.00
				}
				""".formatted(groupId, bob, alice);

		mockMvc.perform(post("/api/expenses/settlements")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + carolToken)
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
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(overpayment))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// Missing settlement -> 404 RESOURCE_NOT_FOUND
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		// Group Service unavailable -> fail-closed 503 GROUP_MEMBERSHIP_UNAVAILABLE
		when(groupMembershipClient.isGroupMember(groupId, alice))
				.thenThrow(new GroupMembershipUnavailableException("Group Service down"));
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));
	}

	@Test
	void rejectsNonMembersAndUnauthenticatedCallersAcrossAllExpenseBalanceAndSettlementEndpoints() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID member = UUID.randomUUID();
		UUID otherMember = UUID.randomUUID();
		UUID outsider = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, member)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, otherMember)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, outsider)).thenReturn(false);

		String memberToken = issueJwtForUser(member, 1L);
		String outsiderToken = issueJwtForUser(outsider, 1L);

		String expensePayload = """
				{
				  "groupId": "%s",
				  "description": "Shared flight",
				  "totalAmount": 200.00,
				  "splitType": "EQUAL",
				  "paidByUserId": "%s",
				  "expenseDate": "2026-12-21",
				  "participants": [
				    { "userId": "%s" },
				    { "userId": "%s" }
				  ]
				}
				""".formatted(groupId, member, member, otherMember);

		MvcResult createdExpenseResult = mockMvc.perform(post("/api/expenses")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(expensePayload))
				.andExpect(status().isCreated())
				.andReturn();
		String expenseId = objectMapper.readTree(createdExpenseResult.getResponse().getContentAsString())
				.get("id").asString();

		String settlementPayload = """
				{
				  "groupId": "%s",
				  "fromUserId": "%s",
				  "toUserId": "%s",
				  "amount": 50.00
				}
				""".formatted(groupId, otherMember, member);
		String otherMemberToken = issueJwtForUser(otherMember, 1L);
		MvcResult createdSettlementResult = mockMvc.perform(post("/api/expenses/settlements")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + otherMemberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(settlementPayload))
				.andExpect(status().isCreated())
				.andReturn();
		String settlementId = objectMapper.readTree(createdSettlementResult.getResponse().getContentAsString())
				.get("id").asString();

		// Unauthenticated -> 401 across endpoints
		mockMvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content(expensePayload))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/{id}", expenseId)).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}", groupId)).andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/expenses/{id}", expenseId).contentType(MediaType.APPLICATION_JSON).content(expensePayload))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/expenses/{id}", expenseId)).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId)).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, member))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}/simplified-debts", groupId))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/expenses/settlements").contentType(MediaType.APPLICATION_JSON).content(settlementPayload))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", settlementId))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements", groupId))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements/user/{userId}", groupId, member))
				.andExpect(status().isUnauthorized());

		// Non-member JWT -> 403 across all 12 endpoints
		mockMvc.perform(post("/api/expenses")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(expensePayload))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/{id}", expenseId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(put("/api/expenses/{id}", expenseId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(expensePayload))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/expenses/{id}", expenseId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}/balances/{userId}", groupId, member)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}/simplified-debts", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/expenses/settlements")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(settlementPayload))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/settlements/{settlementId}", settlementId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/expenses/group/{groupId}/settlements/user/{userId}", groupId, member)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden());
	}

	private String issueJwtForUser(UUID userId, long version) {
		redisTemplate.opsForValue().set("circleup:auth:tv:" + userId, String.valueOf(version));
		Instant now = Instant.now();
		SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(userId.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_USER"))
				.claim("ver", version)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}
}
