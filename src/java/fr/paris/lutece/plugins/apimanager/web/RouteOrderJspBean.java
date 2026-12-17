/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.web;

import static fr.paris.lutece.plugins.apimanager.web.right.Constants.RIGHT_MANAGEAPIS;

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.service.ApiService;
import fr.paris.lutece.plugins.apimanager.service.EnvironementService;
import fr.paris.lutece.plugins.apimanager.service.ResourceService;
import fr.paris.lutece.plugins.apimanager.service.RouteOrderService;
import fr.paris.lutece.plugins.apimanager.service.RouteOrderService.RouteOrderEntry;
import fr.paris.lutece.plugins.apimanager.service.RouteOrderService.RouteWarning;
import fr.paris.lutece.portal.service.i18n.I18nService;
import fr.paris.lutece.portal.service.message.AdminMessage;
import fr.paris.lutece.portal.service.message.AdminMessageService;
import fr.paris.lutece.portal.service.admin.AccessDeniedException;
import fr.paris.lutece.portal.service.security.SecurityTokenService;
import fr.paris.lutece.portal.util.mvc.admin.MVCAdminJspBean;
import fr.paris.lutece.portal.util.mvc.admin.annotations.Controller;
import fr.paris.lutece.portal.util.mvc.commons.annotations.Action;
import fr.paris.lutece.portal.util.mvc.commons.annotations.View;
import fr.paris.lutece.util.url.UrlItem;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;

/**
 * Route order page: the routes of an environment in the order the gateway tests them, to check and change it.
 */
@Controller( controllerJsp = "ManageRouteOrder.jsp", controllerPath = "jsp/admin/plugins/apimanager/", right = RIGHT_MANAGEAPIS )
public class RouteOrderJspBean extends MVCAdminJspBean
{
    private static final long serialVersionUID = 1L;

    // Templates
    private static final String TEMPLATE_MANAGE_ROUTE_ORDER = "/admin/plugins/apimanager/api/manage_route_order.html";

    // Views and actions
    private static final String VIEW_MANAGE_ROUTE_ORDER = "manageRouteOrder";
    private static final String ACTION_SAVE_ROUTE_ORDER = "saveRouteOrder";
    private static final String ACTION_RESET_ROUTE_ORDER = "resetRouteOrder";
    private static final String ACTION_CONFIRM_RESET_ROUTE_ORDER = "confirmResetRouteOrder";

    // Parameters
    private static final String PARAMETER_ENVIRONMENT = "environment_uuid";
    private static final String PARAMETER_ROUTE_ORDER = "route_order";
    private static final String PARAMETER_API = "api_uuid";

    // Properties
    private static final String PROPERTY_PAGE_TITLE = "apimanager.manage_route_order.pageTitle";

    // Markers
    private static final String MARK_ENVIRONMENT_LIST = "environment_list";
    private static final String MARK_ENVIRONMENT = "environment";
    private static final String MARK_API_LIST = "api_list";
    private static final String MARK_API = "api";
    private static final String MARK_ROUTE_LIST = "route_list";
    private static final String MARK_ROUTED_UUIDS = "routed_uuids";
    private static final String MARK_WARNING_COUNT = "warning_count";
    private static final String MARK_WARNING_MESSAGES = "warning_messages";

    // Messages
    private static final String INFO_ORDER_SAVED = "apimanager.manage_route_order.info.saved";
    private static final String INFO_ORDER_UNCHANGED = "apimanager.manage_route_order.info.unchanged";
    private static final String INFO_ORDER_RESET = "apimanager.manage_route_order.info.reset";
    private static final String ERROR_ORDER_CHANGED = "apimanager.manage_route_order.error.changed";
    private static final String MESSAGE_CONFIRM_RESET_API = "apimanager.message.confirmResetRouteOrderApi";
    private static final String ERROR_API_REQUIRED = "apimanager.manage_route_order.error.apiRequired";
    private static final String PREFIX_WARNING = "apimanager.manage_route_order.warning.";

    /**
     * The route order page of an environment.
     *
     * @param request
     *            the request
     * @return the page
     */
    @View( value = VIEW_MANAGE_ROUTE_ORDER, defaultView = true )
    public String getManageRouteOrder( final HttpServletRequest request )
    {
        final List<Environement> environments = getEnvironments( );
        final Environement environment = getSelectedEnvironment( request, environments );

        final Map<String, Object> model = getModel( );
        model.put( MARK_ENVIRONMENT_LIST, environments );
        if ( environment != null )
        {
            final List<Api> apis = getApis( environment ).stream( )
                    .sorted( Comparator.comparing( Api::getName, String.CASE_INSENSITIVE_ORDER ).thenComparing( Api::getVersion ) )
                    .collect( Collectors.toList( ) );
            final Api api = getSelectedApi( request, apis );
            // filtered on an API: its routes only, ranked among themselves. Two APIs cannot overlap (ApiService.findOverlappingApi), so
            // the order between the routes of different APIs has no effect
            final List<RouteOrderEntry> routes = RouteOrderService.getInstance( ).getOrderedRoutes( getResources( environment, api ) );
            model.put( MARK_ENVIRONMENT, environment );
            model.put( MARK_API_LIST, apis );
            if ( api != null )
            {
                model.put( MARK_API, api );
            }
            model.put( MARK_ROUTE_LIST, routes );
            model.put( MARK_ROUTED_UUIDS, routes.stream( ).map( RouteOrderEntry::getResource ).filter( ApiService.getInstance( )::isRouted )
                    .map( Resource::getUuid ).collect( Collectors.toList( ) ) );
            model.put( MARK_WARNING_COUNT, routes.stream( ).mapToLong( route -> route.getWarnings( ).size( ) ).sum( ) );
            model.put( MARK_WARNING_MESSAGES, routes.stream( ).collect( Collectors.toMap( route -> route.getResource( ).getUuid( ),
                    route -> route.getWarnings( ).stream( ).map( this::getWarningMessage ).collect( Collectors.toList( ) ) ) ) );
        }
        model.put( SecurityTokenService.MARK_TOKEN, SecurityTokenService.getInstance( ).getToken( request, ACTION_SAVE_ROUTE_ORDER ) );

        return getPage( PROPERTY_PAGE_TITLE, TEMPLATE_MANAGE_ROUTE_ORDER, model );
    }

    /**
     * Saves the order chosen on the page.
     *
     * @param request
     *            the request
     * @return the page
     * @throws AccessDeniedException
     *             if the security token is invalid
     */
    @Action( ACTION_SAVE_ROUTE_ORDER )
    public String doSaveRouteOrder( final HttpServletRequest request ) throws AccessDeniedException
    {
        if ( !SecurityTokenService.getInstance( ).validate( request, ACTION_SAVE_ROUTE_ORDER ) )
        {
            throw new AccessDeniedException( "Invalid security token" );
        }
        final Environement environment = getSelectedEnvironment( request, getEnvironments( ) );
        if ( environment == null )
        {
            return redirectView( request, VIEW_MANAGE_ROUTE_ORDER );
        }
        final List<String> order = Arrays.stream( StringUtils.split( StringUtils.defaultString( request.getParameter( PARAMETER_ROUTE_ORDER ) ), ',' ) )
                .map( String::trim ).filter( StringUtils::isNotEmpty ).collect( Collectors.toList( ) );
        final Api api = getSelectedApi( request, getApis( environment ) );
        if ( api == null )
        {
            // the view of all the APIs is read only: the order is changed API by API, so that no other API is desynchronized
            addError( ERROR_API_REQUIRED, getLocale( ) );
            return redirect( request, VIEW_MANAGE_ROUTE_ORDER, pageParameters( environment, null ) );
        }
        try
        {
            // only the routes of the API are ordered, the other APIs never move
            notifyChanges( RouteOrderService.getInstance( ).applyOrder( getResources( environment, api ), order, getUser( ).getEmail( ) ),
                    INFO_ORDER_SAVED );
        }
        catch( final IllegalArgumentException e )
        {
            addError( ERROR_ORDER_CHANGED, getLocale( ) );
        }
        return redirect( request, VIEW_MANAGE_ROUTE_ORDER, pageParameters( environment, api.getUuid( ) ) );
    }

    /**
     * Asks for a confirmation before giving back to all the routes of an API their computed order.
     *
     * @param request
     *            the request
     * @return the confirmation message
     */
    @Action( ACTION_CONFIRM_RESET_ROUTE_ORDER )
    public String getConfirmResetRouteOrder( final HttpServletRequest request )
    {
        final Environement environment = getSelectedEnvironment( request, getEnvironments( ) );
        if ( environment == null )
        {
            return redirectView( request, VIEW_MANAGE_ROUTE_ORDER );
        }
        final Api api = getSelectedApi( request, getApis( environment ) );
        if ( api == null )
        {
            addError( ERROR_API_REQUIRED, getLocale( ) );
            return redirect( request, VIEW_MANAGE_ROUTE_ORDER, pageParameters( environment, null ) );
        }
        final UrlItem url = new UrlItem( getActionUrl( ACTION_RESET_ROUTE_ORDER ) );
        url.addParameter( PARAMETER_ENVIRONMENT, environment.getUuid( ) );
        url.addParameter( PARAMETER_API, api.getUuid( ) );
        url.addParameter( SecurityTokenService.PARAMETER_TOKEN, SecurityTokenService.getInstance( ).getToken( request, ACTION_RESET_ROUTE_ORDER ) );
        return redirect( request, AdminMessageService.getMessageUrl( request, MESSAGE_CONFIRM_RESET_API,
                new Object [ ] { environment.getName( ), api.getName( ) + " " + api.getVersion( ) }, url.getUrl( ), AdminMessage.TYPE_CONFIRMATION ) );
    }

    /**
     * Gives back to all the routes of an API their computed order.
     *
     * @param request
     *            the request
     * @return the page
     * @throws AccessDeniedException
     *             if the security token is invalid
     */
    @Action( ACTION_RESET_ROUTE_ORDER )
    public String doResetRouteOrder( final HttpServletRequest request ) throws AccessDeniedException
    {
        if ( !SecurityTokenService.getInstance( ).validate( request, ACTION_RESET_ROUTE_ORDER ) )
        {
            throw new AccessDeniedException( "Invalid security token" );
        }
        final Environement environment = getSelectedEnvironment( request, getEnvironments( ) );
        if ( environment == null )
        {
            return redirectView( request, VIEW_MANAGE_ROUTE_ORDER );
        }
        final Api api = getSelectedApi( request, getApis( environment ) );
        if ( api == null )
        {
            addError( ERROR_API_REQUIRED, getLocale( ) );
            return redirect( request, VIEW_MANAGE_ROUTE_ORDER, pageParameters( environment, null ) );
        }
        final Set<String> changedApis = RouteOrderService.getInstance( ).resetOrder( getResources( environment, api ), getUser( ).getEmail( ) );
        notifyChanges( changedApis, INFO_ORDER_RESET );
        return redirect( request, VIEW_MANAGE_ROUTE_ORDER, pageParameters( environment, api.getUuid( ) ) );
    }

    /**
     * The published APIs whose routes moved no longer match their configuration: they become desynchronized, and the update action
     * of the operations page regenerates their routes.
     */
    private void notifyChanges( final Set<String> changedApis, final String strInfoKey )
    {
        if ( changedApis.isEmpty( ) )
        {
            addInfo( INFO_ORDER_UNCHANGED, getLocale( ) );
            return;
        }
        ApiService.getInstance( ).markDesynchronized( changedApis, getUser( ).getEmail( ) );
        addInfo( strInfoKey, getLocale( ) );
    }

    private String getWarningMessage( final RouteWarning warning )
    {
        final RouteOrderEntry other = warning.getOther( );
        return I18nService.getLocalizedString( PREFIX_WARNING + warning.getType( ),
                new Object [ ] { String.valueOf( other.getPosition( ) ), other.getResource( ).getName( ) }, getLocale( ) );
    }

    private List<Environement> getEnvironments( )
    {
        final EnvironementService service = EnvironementService.getInstance( );
        return service.getEntitiesListByIds( service.getIdEntitiesList( ) ).stream( ).sorted( Comparator.comparing( Environement::getName ) )
                .collect( Collectors.toList( ) );
    }

    private Environement getSelectedEnvironment( final HttpServletRequest request, final List<Environement> environments )
    {
        final String strUuid = request.getParameter( PARAMETER_ENVIRONMENT );
        return environments.stream( ).filter( env -> env.getUuid( ).equals( strUuid ) ).findFirst( )
                .orElse( StringUtils.isEmpty( strUuid ) && !environments.isEmpty( ) ? environments.get( 0 ) : null );
    }

    private static Map<String, String> pageParameters( final Environement environment, final String strApiUuid )
    {
        final Map<String, String> parameters = new HashMap<>( );
        parameters.put( PARAMETER_ENVIRONMENT, environment.getUuid( ) );
        if ( strApiUuid != null )
        {
            parameters.put( PARAMETER_API, strApiUuid );
        }
        return parameters;
    }

    private static Predicate<Api> distinctByUuid( )
    {
        final Set<String> seen = new HashSet<>( );
        return api -> seen.add( api.getUuid( ) );
    }

    private List<Api> getApis( final Environement environment )
    {
        return getResources( environment ).stream( ).map( Resource::getApi ).filter( distinctByUuid( ) ).collect( Collectors.toList( ) );
    }

    /**
     * @return the API chosen in the request, or null for all the APIs of the environment
     */
    private Api getSelectedApi( final HttpServletRequest request, final List<Api> apis )
    {
        final String strUuid = request.getParameter( PARAMETER_API );
        return apis.stream( ).filter( api -> api.getUuid( ).equals( strUuid ) ).findFirst( ).orElse( null );
    }

    /**
     * The resources whose routes may be generated on an environment: those of the APIs that are not archived.
     */
    private Collection<Resource> getResources( final Environement environment, final Api api )
    {
        return getResources( environment ).stream( ).filter( resource -> api == null || api.getUuid( ).equals( resource.getApi( ).getUuid( ) ) )
                .collect( Collectors.toList( ) );
    }

    private Collection<Resource> getResources( final Environement environment )
    {
        return ResourceService.getInstance( ).getResourcesByEnvironementUuid( environment.getUuid( ) ).stream( )
                .filter( resource -> resource.getApi( ) != null && !resource.getApi( ).getArchived( ) ).collect( Collectors.toList( ) );
    }
}
