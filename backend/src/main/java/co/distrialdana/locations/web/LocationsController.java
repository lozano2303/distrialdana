package co.distrialdana.locations.web;

import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.locations.service.AgencyAdminService;
import co.distrialdana.locations.service.AgencyAdminService.AgencyChanges;
import co.distrialdana.locations.service.AgencyAdminService.Tagged;
import co.distrialdana.locations.service.AgencyStaffService;
import co.distrialdana.locations.service.TerritoryService;
import co.distrialdana.locations.service.TerritoryViews.AgencyView;
import co.distrialdana.locations.service.TerritoryViews.DepartmentView;
import co.distrialdana.locations.service.TerritoryViews.MunicipalityPage;
import co.distrialdana.locations.service.TerritoryViews.PublicAgencyView;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.Accounts.StaffMember;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Rutas de ubicaciones (contracts/04-locations.yaml, HU-LOC-001). */
@RestController
@RequestMapping(LocationsController.BASE)
class LocationsController {

	static final String BASE = "/api/v1/locations";

	private static final int MAX_PAGE_SIZE = 100;

	private final TerritoryService territory;

	private final AgencyAdminService admin;

	private final AgencyStaffService staff;

	LocationsController(TerritoryService territory, AgencyAdminService admin, AgencyStaffService staff) {
		this.territory = territory;
		this.admin = admin;
		this.staff = staff;
	}

	@GetMapping("/departments")
	ResponseEntity<Items<DepartmentView>> departments() {
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
			.body(new Items<>(territory.departments()));
	}

	/** La cobertura puede cambiar: se guarda en caché solo 5 minutos. */
	@GetMapping("/municipalities")
	ResponseEntity<MunicipalityPage> municipalities(@RequestParam(required = false) String q,
			@RequestParam(required = false) Integer departmentId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
			.body(territory.searchMunicipalities(q, departmentId, page, size));
	}

	/** Para Contacto, sin sesión (CA5). Como los municipios, la cobertura puede cambiar: caché de 5 minutos. */
	@GetMapping("/coverage")
	ResponseEntity<Items<PublicAgencyView>> coverage() {
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
			.body(new Items<>(territory.publicCoverage()));
	}

	@GetMapping("/agencies")
	@PreAuthorize("hasAnyRole('admin', 'sales_advisor', 'merchandiser', 'marketing_coordinator')")
	Items<AgencyView> agencies() {
		return new Items<>(territory.agencies());
	}

	@GetMapping("/agencies/{agencyId}")
	@PreAuthorize("hasAnyRole('admin', 'sales_advisor', 'merchandiser', 'marketing_coordinator')")
	ResponseEntity<AgencyView> agency(@PathVariable int agencyId) {
		Tagged agency = admin.get(agencyId);
		return ResponseEntity.ok().eTag(agency.tag()).body(agency.agency());
	}

	@PostMapping("/agencies")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<AgencyView> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AgencyRequest request,
			HttpServletRequest http) {
		AgencyView agency = admin.create(userId(jwt), new AgencyChanges(request.name(), request.municipalityId(),
				request.isHeadquarters(), null), ip(http));
		return ResponseEntity.created(URI.create(BASE + "/agencies/" + agency.agencyId()))
			.eTag(admin.get(agency.agencyId()).tag())
			.body(agency);
	}

	@PatchMapping("/agencies/{agencyId}")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<AgencyView> update(@AuthenticationPrincipal Jwt jwt, @PathVariable int agencyId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody AgencyPatchRequest request, HttpServletRequest http) {
		Tagged agency = admin.update(userId(jwt), agencyId, new AgencyChanges(request.name(),
				request.municipalityId(), request.isHeadquarters(), request.isActive()), ifMatch, ip(http));
		return ResponseEntity.ok().eTag(agency.tag()).body(agency.agency());
	}

	@PutMapping("/agencies/{agencyId}/coverage")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<Void> replaceCoverage(@AuthenticationPrincipal Jwt jwt, @PathVariable int agencyId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody CoverageRequest request, HttpServletRequest http) {
		String tag = admin.replaceCoverage(userId(jwt), agencyId, request.municipalityIds(), ifMatch, ip(http));
		return ResponseEntity.noContent().eTag(tag).build();
	}

	@GetMapping("/agencies/{agencyId}/staff")
	@PreAuthorize("hasRole('admin')")
	Items<StaffMember> staff(@PathVariable int agencyId) {
		return new Items<>(staff.staff(agencyId));
	}

	@PutMapping("/agencies/{agencyId}/staff")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<Void> replaceStaff(@AuthenticationPrincipal Jwt jwt, @PathVariable int agencyId,
			@Valid @RequestBody StaffRequest request, HttpServletRequest http) {
		staff.replace(userId(jwt), agencyId, request.userIds(), ip(http));
		return ResponseEntity.noContent().build();
	}

	record Items<T>(List<T> items) {

		Items {
			items = List.copyOf(items);
		}

	}

	private static UUID userId(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

	private static InetAddress ip(HttpServletRequest http) {
		return InetAddress.ofLiteral(http.getRemoteAddr());
	}

}
