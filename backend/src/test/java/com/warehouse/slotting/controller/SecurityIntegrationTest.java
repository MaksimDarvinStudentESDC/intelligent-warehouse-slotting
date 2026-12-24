package com.warehouse.slotting.controller;
import com.warehouse.slotting.config.SecurityConfig;
import com.warehouse.slotting.security.CustomUserDetailsService;
import com.warehouse.slotting.dto.auth.*;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.UserRepository;
import com.warehouse.slotting.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@WebMvcTest(controllers={AuthController.class,UserAdministrationController.class,CatalogController.class,LocationController.class,ClassificationController.class,HardConstraintsController.class,RecommendationController.class,PlacementController.class,StockMovementController.class})
@Import({SecurityConfig.class, CustomUserDetailsService.class})
class SecurityIntegrationTest {
    @Autowired MockMvc mvc;
    @MockitoBean UserRepository users;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean AuthService auth;
    @MockitoBean UserAdministrationService userAdministration;
    @MockitoBean CatalogService catalog;
    @MockitoBean LocationService locations;
    @MockitoBean ClassificationService classification;
    @MockitoBean HardConstraintsService constraints;
    @MockitoBean RecommendationService recommendations;
    @MockitoBean PlacementService placement;
    @MockitoBean StockMovementService movements;
    record Endpoint(String method,String path,Set<UserRole> allowed) {}
    static Stream<Arguments> matrix() {
        var warehouse=Set.of(UserRole.operator,UserRole.manager,UserRole.planner);
        var op=Set.of(UserRole.operator); var pl=Set.of(UserRole.planner);
        var endpoints=List.of(new Endpoint("POST","/api/products",pl),new Endpoint("GET","/api/products/catalog",pl),new Endpoint("GET","/api/warehouses/1/compatibility-groups",pl),new Endpoint("PUT","/api/products/1",pl),new Endpoint("POST","/api/products/1/archive",pl),new Endpoint("POST","/api/batches",op),new Endpoint("GET","/api/warehouses/1/batches",warehouse),new Endpoint("GET","/api/warehouses/1/locations",warehouse),new Endpoint("GET","/api/constraints/batches/1/locations/1",op),new Endpoint("GET","/api/recommendations/batches/1",op),new Endpoint("POST","/api/classifications/run",pl),new Endpoint("GET","/api/auth/me",EnumSet.allOf(UserRole.class)),new Endpoint("POST","/api/placements/confirm",op),new Endpoint("GET","/api/warehouses/1/movements",warehouse),new Endpoint("GET","/api/rbac-test-unknown",Set.of()));
        return Arrays.stream(UserRole.values()).flatMap(role->endpoints.stream().map(e->Arguments.of(role,e.method(),e.path(),e.allowed().contains(role)?(e.method().equals("PUT") || (e.method().equals("POST") && !e.path().endsWith("/archive")) ? 400 : 200):403)));
    }
    private void account(UserRole role,boolean active) {
        var user=new User("test","Test","hash",role); user.setActive(active);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(decoder.decode("test-token")).thenReturn(Jwt.withTokenValue("test-token").header("alg","HS256").subject("1").claim("role","ADMIN").build());
    }
    @ParameterizedTest @MethodSource("matrix") void checksMatrix(UserRole role,String method,String path,int expected) throws Exception {
        account(role,true);
        when(movements.history(1L,null,null,null,null,0,20)).thenReturn(org.springframework.data.domain.Page.empty(org.springframework.data.domain.PageRequest.of(0,20)));
        when(auth.getCurrentUser(1L)).thenReturn(new UserResponse(1L,"test","Test",role));
        when(recommendations.recommend(1L,null,"nearest_feasible")).thenReturn(new com.warehouse.slotting.dto.RecommendationResponse(1L,"nearest_feasible",0,List.of()));
        var request=request(HttpMethod.valueOf(method),path).header("Authorization","Bearer test-token");
        if (method.equals("POST") || method.equals("PUT")) {
            request.contentType("application/json").content("[]");
        }
        mvc.perform(request).andExpect(status().is(expected));
    }
    @Test
    void plannerCanReadCompatibilityGroupDetails() throws Exception {
        account(UserRole.planner, true);
        when(catalog.compatibilityGroups(1L)).thenReturn(List.of(
                new com.warehouse.slotting.dto.CompatibilityGroupResponse(9L, "FOOD", "Food products")));
        mvc.perform(get("/api/warehouses/1/compatibility-groups").header("Authorization", "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(9))
                .andExpect(jsonPath("$[0].code").value("FOOD"))
                .andExpect(jsonPath("$[0].name").value("Food products"));
        mvc.perform(get("/api/warehouses/1/compatibility-groups"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void plannerCanUpdateAndArchiveProduct() throws Exception {
        account(UserRole.planner, true);
        when(catalog.updateProduct(eq(1L), any())).thenReturn(productDetails(false));
        when(catalog.archiveProduct(1L)).thenReturn(productDetails(true));
        mvc.perform(put("/api/products/1").header("Authorization", "Bearer test-token")
                .contentType("application/json").content("""
                        {"sku":"UPDATED","name":"Edited product","lengthMm":100,"widthMm":100,
                         "heightMm":100,"unitWeightKg":1,"outboundFlow":"PICKING"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sku").value("UPDATED"))
                .andExpect(jsonPath("$.archived").value(false));
        mvc.perform(post("/api/products/1/archive").header("Authorization", "Bearer test-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.archived").value(true));
    }

    private static com.warehouse.slotting.dto.ProductDetailsResponse productDetails(boolean archived) {
        return new com.warehouse.slotting.dto.ProductDetailsResponse(1L, 1L, "UPDATED", "Edited product",
                100, 100, 100, java.math.BigDecimal.ONE, java.math.BigDecimal.ONE,
                null, null, OutboundFlow.PICKING, archived);
    }
    @Test
    void adminCanListAccountsAndNonAdminCannotManageThem() throws Exception {
        account(UserRole.admin, true);
        when(userAdministration.list()).thenReturn(List.of(
                new AdminUserResponse(1L, "admin", "Admin", UserRole.admin, true)));
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer test-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        account(UserRole.operator, true);
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer test-token"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer test-token"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/1/role").header("Authorization", "Bearer test-token"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users/1/deactivate").header("Authorization", "Bearer test-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidAccountCreationDoesNotExposeSubmittedPassword() throws Exception {
        account(UserRole.admin, true);
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer test-token")
                .contentType("application/json").content("""
                        {"login":"new-user","fullName":"New User","password":"secret7","role":"operator"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret7"))));
        verifyNoInteractions(userAdministration);
    }
    @Test void noToken() throws Exception {
        mvc.perform(get("/api/warehouses/1/locations"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value("/api/warehouses/1/locations"))
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(jsonPath("$.requestId").isString());
    }
    @Test void invalidToken() throws Exception {
        when(decoder.decode("bad")).thenThrow(new BadJwtException("private-token-decoder-detail"));
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer bad"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("invalid_token")))
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private-token-decoder-detail"))))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private-token-decoder-detail"))));
    }

    @Test void forbiddenUsesTheSameEnvelope() throws Exception {
        account(UserRole.operator, true);
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.path").value("/api/admin/users"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.requestId").isString());
        verifyNoInteractions(userAdministration);
    }
    @Test void disabledAccount() throws Exception { account(UserRole.operator,false); mvc.perform(get("/api/auth/me").header("Authorization","Bearer test-token")).andExpect(status().isUnauthorized()); }
    @Test void missingAccount() throws Exception { account(UserRole.operator,true); when(users.findById(1L)).thenReturn(Optional.empty()); mvc.perform(get("/api/auth/me").header("Authorization","Bearer test-token")).andExpect(status().isUnauthorized()); }
    @Test void publicLogin() throws Exception {
        when(auth.login(any())).thenReturn(new LoginResponse("token","Bearer",1800,new UserResponse(1L,"test","Test",UserRole.operator)));
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"login\":\"test\",\"password\":\"password\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").value("token")).andExpect(jsonPath("$.user.role").value("operator")).andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }
    @Test void invalidCredentials() throws Exception { when(auth.login(any())).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED)); mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"login\":\"test\",\"password\":\"wrong\"}")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED")); }
    @Test void invalidLoginBody() throws Exception { mvc.perform(post("/api/auth/login").contentType("application/json").content("{}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR")); verifyNoInteractions(auth); }
}
