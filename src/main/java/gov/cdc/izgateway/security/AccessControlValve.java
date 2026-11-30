package gov.cdc.izgateway.security;

import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;

import gov.cdc.izgateway.logging.ClientIpResolver;
import gov.cdc.izgateway.logging.RequestContext;
import gov.cdc.izgateway.logging.info.HostInfo;
import gov.cdc.izgateway.service.IAccessControlService;
import gov.cdc.izgateway.utils.SystemUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Performs access control checks on the requester based on certificate and
 * sourceIP address of the request.
 */
@Slf4j
@Component("valveAccessControl")
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AccessControlValve extends ValveBase {
	/**
	 * Set this value to false to disable blacklist security.  This is here so we can turn it off by
	 * setting an environment variable if it causes any problems.
	 */
	@Value("${security.blacklist.disabled:false}")
	private boolean blacklistingDisabled;

	private static boolean NON_LOCAL_TESTING = false; // NOSONAR for debugging
    private static final List<String> LOCAL_HOST_IPS = Arrays.asList(HostInfo.LOCALHOST_IP4, "0:0:0:0:0:0:0:1", HostInfo.LOCALHOST_IP6);
    /** Health check endpoints that load balancer and container probes reach without a credential. */
    private static final Set<String> HEALTH_CHECK_PATHS = Set.of("/rest/health", "/rest/healthy");
    
    private final IAccessControlService accessControls;

    /**
     * Create the valve using the supplied access control service.
     * @param accessControls
     */
    @Autowired
	public AccessControlValve(IAccessControlService accessControls) {
    	this.accessControls = accessControls;
    }

    @Override
    public void invoke(Request req, Response resp) throws IOException, ServletException {
        if (accessAllowed(req, resp)) {
        	try {
        		this.getNext().invoke(req, resp);
        	} finally {
            	MDC.remove(Roles.NOT_ADMIN_HEADER);
            	RequestContext.getRoles().clear();
        	}
        }
    }
    
    /**
     * Implements main code using HttpServletRequest and HttpServletResponse to
     * enable testing with mocks.
     *
     * @param req  The request object
     * @param resp The response object
     * @return true if access is allowed
     */
    public boolean accessAllowed(HttpServletRequest req, HttpServletResponse resp) {
        IzgPrincipal principal = RequestContext.getPrincipal();

        String user = null;
        String path = req.getRequestURI();
        if (path != null && path.contains(";")) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        String host = req.getRemoteHost();
        // For log messages: the original caller and, behind a load balancer, the load balancer.
        String caller = describeCaller(req, host);
        boolean notAdminHeader = false;
        
        Set<String> theRoles = RequestContext.initRoles();
        // Save non-admin header status in the MDC [for testing, avoids admin overrides].
        if (req.getHeader(Roles.NOT_ADMIN_HEADER) != null) {
        	MDC.put(Roles.NOT_ADMIN_HEADER, "true");
        	theRoles.add(Roles.NOT_ADMIN_HEADER);
        	notAdminHeader = true;
        }
        
        if (principal == null) {
            if (!isLocalHost(req.getRemoteHost())) {
            	log.error("Access denied to protected URL {} address by unauthenticated user at {}", path, caller);
                resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            user = "localhost@" + SystemUtils.getHostname();
        } else {
            user = principal.getName();
        }

        // Local user has Admin level access to everything.
        if (!notAdminHeader && isLocalHost(req.getRemoteHost())) {
        	theRoles.add(Roles.ADMIN);
    		// Access via localhost implies role = ADMIN.
    		log.trace("Access granted to protected URL {} address by {} at {}", path, user, caller);
        	return true;
        }
        String method = req.getMethod();
        List<String> roles = accessControls.getAllowedRoles(RequestMethod.valueOf(method), path);
        Boolean check = accessControls.checkAccess(user, method, path); 
        // True response means OK to access.
        if (Boolean.TRUE.equals(check)) {
        	log.trace("Access granted to protected URL {} address by {} at {}", path, user, caller);
        	updateRoles(user, theRoles);
        	return true;
        }
        
        // Health Checks can come from AWS Infrastructure, so allow them unconditionally.
        if (isHealthCheck(path)) {
        	log.trace("Access granted to health check {} address by {} at {}", path, user, caller);
        	updateRoles(user, theRoles);
        	return true;
        }
        
        // False response means NOT OK to access.
        if (Boolean.FALSE.equals(check)) {
	        log.error("Access denied to protected URL {} address by {} at {} due to missing roles {}", path, user, caller, roles);
	        resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
	        return false;
        } 
        
        if (isSwagger(path, user)) {
        	log.trace("Access granted to swagger documentation {} address by {} at {}", path, user, caller);
        	updateRoles(user, theRoles);
        	return true;
        } 
        
        // Null response means path unknown. This could be swagger documentation
        log.error("Access denied to unknown path {} address by {} at {}", path, user, caller);
        resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
        return false;
    }

	/**
	 * Describe where a request came from for log messages.
	 * @param req	The request
	 * @param host	The direct peer (behind a load balancer, the load balancer)
	 * @return	"client via host" when the original caller differs from the direct peer
	 * (see {@link ClientIpResolver}), otherwise just host.
	 */
	static String describeCaller(HttpServletRequest req, String host) {
		String client = ClientIpResolver.getClientIpAddress(req);
		return client == null || client.equals(host) ? host : client + " via " + host;
	}

	private void updateRoles(String user, Set<String> theRoles) {
		if (accessControls.isUserInRole(user, Roles.ADMIN)) {
			theRoles.add(Roles.ADMIN);
		}
		if (accessControls.isUserDenied(user)) {
			theRoles.add(Roles.BLACKLIST);
		}
	}

    /**
     * Returns true if the path is a Swagger documentation path and the user has admin role.
     * Swagger documentation is restricted to admin users only. {@code X-Not-Admin: true}
     * header in test requests suppresses admin behaviour within the application itself but
     * does not affect this valve-level DB role check.
     *
     * @param path the request path
     * @param user the authenticated user identifier
     * @return true if the user is admin and the path is a swagger documentation path
     */
    private boolean isSwagger(String path, String user) {
		return path != null && path.startsWith("/swagger/") && accessControls.isUserInRole(user, Roles.ADMIN);
	}
    
    /**
     * Returns true if the path is one of the health check endpoints that infrastructure
     * probes unauthenticated.
     * <p>
     * Matched exactly rather than by suffix. A suffix match grants this bypass to any path
     * that happens to end in {@code /health} or {@code /healthy}, including ones added later
     * under another controller, which is more than the probes need.
     * <p>
     * The Hub is the only application that installs this valve, so the set holds only its two
     * paths. The Transformation Service has its own valve
     * ({@code gov.cdc.izgateway.xform.security.AccessControlValve}) and no health bypass; add
     * entries here only for an application that actually installs this one. The Hub sets no
     * servlet context path, so the request URI matches the controller mapping.
     *
     * @param path the request path
     * @return true if the path is a health check endpoint
     */
    private boolean isHealthCheck(String path) {
		return path != null && !path.contains(";") && HEALTH_CHECK_PATHS.contains(path);
	}

	/**
	 * Return true if the host address is one of the IP addresses that identify it as running on localhost
	 * @param remoteHost	The host address to check.
	 * @return true if the remoteHost is localhost.
	 */
	public static boolean isLocalHost(String remoteHost) {
    	if (NON_LOCAL_TESTING) {
    		return false;
    	}
    	return LOCAL_HOST_IPS.contains(remoteHost);
    }
}
