package com.vi.tenantservice.api.controller;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vi.tenantservice.api.facade.PlatformDpiaMasterDataFacade;
import com.vi.tenantservice.api.facade.TenantDpaFacade;
import com.vi.tenantservice.api.facade.TenantLegalDraftFacade;
import com.vi.tenantservice.api.facade.TenantServiceFacade;
import com.vi.tenantservice.api.facade.TranslationFacade;
import com.vi.tenantservice.api.model.RestrictedTenantDTO;
import com.vi.tenantservice.api.model.Theming;
import com.vi.tenantservice.api.service.BrandingAssetDecoder.DecodedAsset;
import com.vi.tenantservice.api.service.DpaSignedNoticeHintService;
import com.vi.tenantservice.api.service.PublicBrandingAssetService;
import com.vi.tenantservice.api.service.TenantDpaService;
import com.vi.tenantservice.api.service.TenantIdAllocationService;
import com.vi.tenantservice.api.service.TenantMediaService;
import com.vi.tenantservice.config.security.AuthorisationService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Serves the public branding image through the real MVC dispatch, because the revalidation
 * behaviour under test (ETag / If-None-Match) is produced by Spring's conditional-GET processing of
 * the returned {@code ResponseEntity}, not by controller code alone.
 */
@ExtendWith(MockitoExtension.class)
class TenantControllerBrandingAssetTest {

  @Mock private TenantServiceFacade tenantServiceFacade;
  @Mock private AuthorisationService authorisationService;
  @Mock private TenantDtoMapper tenantDtoMapper;
  @Mock private TenantDpaService tenantDpaService;
  @Mock private TenantDpaFacade tenantDpaFacade;
  @Mock private TenantLegalDraftFacade tenantLegalDraftFacade;
  @Mock private com.vi.tenantservice.api.facade.TenantLegalProposalFacade tenantLegalProposalFacade;

  @Mock private com.vi.tenantservice.api.facade.TenantLegalVersionFacade tenantLegalVersionFacade;
  @Mock private TranslationFacade translationFacade;
  @Mock private TenantMediaService tenantMediaService;
  @Mock private TenantIdAllocationService tenantIdAllocationService;
  @Mock private PublicBrandingAssetService publicBrandingAssetService;
  @Mock private PlatformDpiaMasterDataFacade platformDpiaMasterDataFacade;
  @Mock private DpaSignedNoticeHintService dpaSignedNoticeHintService;
  @Mock private com.vi.tenantservice.api.service.PlatformLegalNoteService platformLegalNoteService;

  @InjectMocks private TenantController controller;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
  }

  @Test
  void getPublicBrandingAsset_shouldAnswerNotModifiedWhenTheClientAlreadyHoldsTheImage()
      throws Exception {
    when(publicBrandingAssetService.find("logo"))
        .thenReturn(Optional.of(new DecodedAsset("image/png", "logo-bytes".getBytes(UTF_8))));

    var etag =
        mockMvc
            .perform(get("/tenant/public/branding/logo"))
            .andExpect(status().isOk())
            .andExpect(header().exists(HttpHeaders.ETAG))
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.ETAG);

    mockMvc
        .perform(get("/tenant/public/branding/logo").header(HttpHeaders.IF_NONE_MATCH, etag))
        .andExpect(status().isNotModified());
  }

  @Test
  void getPublicBrandingAsset_shouldKeepAnsweringNotFoundWhenNoImageIsConfigured()
      throws Exception {
    when(publicBrandingAssetService.find("logo")).thenReturn(Optional.empty());

    mockMvc.perform(get("/tenant/public/branding/logo")).andExpect(status().isNotFound());
  }

  @Test
  void mailImageUrlSelectsItsTenantAndRevalidatesItsOwnBytes() throws Exception {
    when(publicBrandingAssetService.find(7L, "logo"))
        .thenReturn(Optional.of(new DecodedAsset("image/png", "tenant-seven".getBytes(UTF_8))));
    when(publicBrandingAssetService.find(8L, "logo"))
        .thenReturn(Optional.of(new DecodedAsset("image/png", "tenant-eight".getBytes(UTF_8))));
    var etag =
        mockMvc
            .perform(get("/tenant/public/branding/7/logo"))
            .andExpect(status().isOk())
            .andExpect(content().bytes("tenant-seven".getBytes(UTF_8)))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=300, public"))
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.ETAG);
    mockMvc
        .perform(get("/tenant/public/branding/7/logo").header(HttpHeaders.IF_NONE_MATCH, etag))
        .andExpect(status().isNotModified());
    mockMvc
        .perform(get("/tenant/public/branding/8/logo").header(HttpHeaders.IF_NONE_MATCH, etag))
        .andExpect(status().isOk())
        .andExpect(content().bytes("tenant-eight".getBytes(UTF_8)));
  }

  @Test
  void tenantPinnedRouteIgnoresTheRequestHostsTenant() throws Exception {
    when(publicBrandingAssetService.find(12L, "logo"))
        .thenReturn(Optional.of(new DecodedAsset("image/png", "tenant-twelve".getBytes(UTF_8))));

    mockMvc
        .perform(
            get("/tenant/public/branding/12/logo")
                .header(HttpHeaders.HOST, "platform.example.org")
                .header("Origin", "https://platform.example.org"))
        .andExpect(status().isOk())
        .andExpect(content().bytes("tenant-twelve".getBytes(UTF_8)));

    verify(publicBrandingAssetService, never()).find(anyString());
  }

  @Test
  void tenantPinnedFaviconIsServed() throws Exception {
    when(publicBrandingAssetService.find(12L, "favicon"))
        .thenReturn(Optional.of(new DecodedAsset("image/x-icon", "icon".getBytes(UTF_8))));

    mockMvc
        .perform(get("/tenant/public/branding/12/favicon"))
        .andExpect(status().isOk())
        .andExpect(content().bytes("icon".getBytes(UTF_8)));
  }

  @Test
  void tenantPinnedRouteAnswersNotFoundForUnknownTenantOrAsset() throws Exception {
    when(publicBrandingAssetService.find(99L, "logo")).thenReturn(Optional.empty());
    when(publicBrandingAssetService.find(12L, "smtpPassword")).thenReturn(Optional.empty());

    mockMvc.perform(get("/tenant/public/branding/99/logo")).andExpect(status().isNotFound());
    mockMvc
        .perform(get("/tenant/public/branding/12/smtpPassword"))
        .andExpect(status().isNotFound());
  }

  @Test
  void getPublicPlatformBranding_shouldServeThePlatformLogoAndColourAsTenantZero()
      throws Exception {
    when(tenantServiceFacade.getPlatformBrandingTenant())
        .thenReturn(
            Optional.of(
                new RestrictedTenantDTO()
                    .id(0L)
                    .theming(new Theming().logo("main-logo").primaryColor("#a5000a"))));

    mockMvc
        .perform(get("/tenant/public/platform"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(0))
        .andExpect(jsonPath("$.theming.logo").value("main-logo"))
        .andExpect(jsonPath("$.theming.primaryColor").value("#a5000a"));
  }

  @Test
  void getPublicPlatformBranding_shouldAnswerNotFoundWhenNoPlatformBrandingExists()
      throws Exception {
    when(tenantServiceFacade.getPlatformBrandingTenant()).thenReturn(Optional.empty());

    mockMvc.perform(get("/tenant/public/platform")).andExpect(status().isNotFound());
  }
}
