/*
 * Copyright (c) 2002-2025, City of Paris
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

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.api.ApiStatusEnum;
import fr.paris.lutece.plugins.apimanager.business.client.Client;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.plan.Plan;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.subscription.Subscription;
import fr.paris.lutece.plugins.apimanager.business.subscription.SubscriptionStatusEnum;
import fr.paris.lutece.plugins.apimanager.service.ApiService;
import fr.paris.lutece.plugins.apimanager.service.ClientService;
import fr.paris.lutece.plugins.apimanager.service.EnvironementService;
import fr.paris.lutece.plugins.apimanager.service.ResourceService;
import fr.paris.lutece.plugins.apimanager.service.SubscriptionService;
import fr.paris.lutece.plugins.apimanager.service.generator.IConfigGeneratorService;
import fr.paris.lutece.portal.service.admin.AccessDeniedException;
import fr.paris.lutece.portal.service.message.AdminMessage;
import fr.paris.lutece.portal.service.message.AdminMessageService;
import fr.paris.lutece.portal.service.security.SecurityTokenService;
import fr.paris.lutece.portal.service.spring.SpringContextService;
import fr.paris.lutece.portal.service.util.AppPropertiesService;
import fr.paris.lutece.portal.util.mvc.admin.annotations.Controller;
import fr.paris.lutece.portal.util.mvc.commons.annotations.Action;
import fr.paris.lutece.portal.util.mvc.commons.annotations.View;
import fr.paris.lutece.util.html.AbstractPaginator;
import fr.paris.lutece.util.url.UrlItem;
import org.apache.commons.lang3.StringUtils;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static fr.paris.lutece.plugins.apimanager.web.right.Constants.RIGHT_MANAGESUBSCRIPTIONS;

/**
 * This class provides the user interface to manage Subscription features ( manage, create, modify, remove )
 */
@Controller( controllerJsp = "ManageSubscriptions.jsp", controllerPath = "jsp/admin/plugins/apimanager/", right = RIGHT_MANAGESUBSCRIPTIONS )
public class SubscriptionJspBean extends AbstractJspBean<String, Subscription>
{

    // Templates
    private static final String TEMPLATE_MANAGE_SUBSCRIPTIONS = "/admin/plugins/apimanager/subscription/manage_subscriptions.html";
    private static final String TEMPLATE_CREATE_SUBSCRIPTION = "/admin/plugins/apimanager/subscription/create_subscription.html";

    // Parameters
    private static final String PARAMETER_ID_SUBSCRIPTION = "uuid";
    private static final String PARAMETER_VIEW_FROM_CLIENT = "view_from_client";
    private static final String PARAMETER_UUID_APPLICATION = "uuid_application";
    private static final String PARAMETER_UUID_ENVIRONEMENT = "uuid_environement";
    private static final String PARAMETER_UUID_CLIENT = "uuid_client";
    private static final String PARAMETER_STATUS = "status";
    private static final String PARAMETER_UUID_API = "uuid_api";
    private static final String PARAMETER_UUID_PLAN = "uuid_plan";

    // Filters
    private static final String FILTER_DISPLAY_ARCHIVED = "display_archived";
    private static final String FILTER_ARCHIVED = "archived";

    // Properties for page titles
    private static final String PROPERTY_PAGE_TITLE_MANAGE_SUBSCRIPTIONS = "apimanager.manage_subscriptions.pageTitle";
    private static final String PROPERTY_PAGE_TITLE_CREATE_SUBSCRIPTION = "apimanager.create_subscription.pageTitle";

    // Markers
    private static final String MARK_SUBSCRIPTION_LIST = "subscription_list";
    private static final String MARK_CLIENT_LIST = "client_list";
    private static final String MARK_SUBSCRIPTION = "subscription";
    private static final String MARK_SHOW_GENERATE_BUTTON = "show_generate_button";
    private static final String MARK_ENVIRONMENT_LIST = "environment_list";
    private static final String MARK_API_LIST = "api_list";
    private static final String MARK_PLAN_LIST = "plan_list";
    private static final String MARK_VIEW_FROM_CLIENT = "view_from_client";
    private static final String MARK_SELECTED_ENVIRONMENT_UUID = "selected_environment_uuid";
    private static final String MARK_SELECTED_UUID_API = "selected_uuid_api";
    private static final String MARK_SELECTED_UUID_PLAN = "selected_uuid_plan";
    private static final String MARK_SELECTED_UUID_CLIENT = "selected_uuid_client";

    private static final String JSP_MANAGE_SUBSCRIPTIONS = "jsp/admin/plugins/apimanager/ManageSubscriptions.jsp";

    // Properties
    private static final String MESSAGE_CONFIRM_REMOVE_SUBSCRIPTION = "apimanager.message.confirmRemoveSubscription";

    // Errors
    private static final String ERROR_RESOURCE_NOT_FOUND = "Resource not found";

    // Views
    private static final String VIEW_MANAGE_SUBSCRIPTIONS = "manageSubscriptions";
    private static final String VIEW_CREATE_SUBSCRIPTION = "createSubscription";

    // Actions
    private static final String ACTION_CREATE_SUBSCRIPTION = "createSubscription";
    private static final String ACTION_REMOVE_SUBSCRIPTION = "removeSubscription";
    private static final String ACTION_CONFIRM_REMOVE_SUBSCRIPTION = "confirmRemoveSubscription";

    // Infos
    private static final String INFO_SUBSCRIPTION_CREATED = "apimanager.info.subscription.created";
    private static final String INFO_SUBSCRIPTION_REMOVED = "apimanager.info.subscription.removed";


    // Session variable to store working values
    private Subscription _subscription;
    private List<String> _listIdSubscriptions;
    private HashMap<String, String> _mapFilterCriteria = new HashMap<>( );
    private String _optionOrderBy;

    private final IConfigGeneratorService _configGeneratorService = SpringContextService.getBean( IConfigGeneratorService.BEAN_NAME );

    /**
     * Build the Manage View
     * 
     * @param request
     *            The HTTP request
     * @return The page
     */
    @View( value = VIEW_MANAGE_SUBSCRIPTIONS, defaultView = true )
    public String getManageSubscriptions( HttpServletRequest request )
    {
        _subscription = null;

        // new search only if in pagination mode
        if ( request.getParameter( AbstractPaginator.PARAMETER_PAGE_INDEX ) == null )
        {
            _optionOrderBy = request.getParameter( PARAMETER_SEARCH_ORDER_BY );
            _mapFilterCriteria = (HashMap<String, String>) getFilterCriteriaFromRequest( request );
            final HashMap<String, String> criterias = new HashMap<>( _mapFilterCriteria );
            if ( !_mapFilterCriteria.containsKey( FILTER_DISPLAY_ARCHIVED ) )
            {
                criterias.put( FILTER_ARCHIVED, Boolean.FALSE.toString( ) );
            }
            _listIdSubscriptions = getService( ).getIdEntitiesList( criterias );

            // set CurrentPageIndex of Paginator to null in aim of displays the first page of results
            resetCurrentPageIndexOfPaginator( );
        }


        // recuperation des souscription a chaque resource pour reduire a api/environement
        List<Subscription> fullSubscriptionList = getService().getEntitiesListByIds(_listIdSubscriptions);
        String selectedEnvironementUuid = _mapFilterCriteria.get(PARAMETER_UUID_ENVIRONEMENT);
        String selectedPlanUuid = _mapFilterCriteria.get(PARAMETER_UUID_PLAN);
        String selectedApiUuid = _mapFilterCriteria.get(PARAMETER_UUID_API);
        if(selectedEnvironementUuid != null){
            fullSubscriptionList = fullSubscriptionList.stream().filter(subscription -> subscription.getResource().getEnvironement().getUuid().equals(selectedEnvironementUuid)).collect(Collectors.toList());
        }
        if(selectedPlanUuid != null){
            fullSubscriptionList = fullSubscriptionList.stream().filter(subscription -> subscription.getResource().getPlan().getUuid().equals(selectedPlanUuid)).collect(Collectors.toList());
        }
        if(selectedApiUuid != null){
            fullSubscriptionList = fullSubscriptionList.stream().filter(subscription -> subscription.getResource().getApi().getUuid().equals(selectedApiUuid)).collect(Collectors.toList());
        }

        Collection<Subscription> uniqueByApiAndEnvironement = fullSubscriptionList
                .stream()
                .collect(Collectors.toMap(usr -> Set.of(usr.getResource().getApi().getUuid(), usr.getEnvironement().getUuid(), usr.getClient().getUuid(), usr.getResource().getPlan().getUuid()), Function.identity(), (usr1, usr2) -> usr1))
                .values();


        Map<String, Object> model = getPaginatedListModel( request, MARK_SUBSCRIPTION_LIST, uniqueByApiAndEnvironement.stream().map(Subscription::getUuid).collect(Collectors.toList()), JSP_MANAGE_SUBSCRIPTIONS );

        model.put(MARK_SELECTED_ENVIRONMENT_UUID,_mapFilterCriteria.get(PARAMETER_UUID_ENVIRONEMENT));
        model.put(MARK_SELECTED_UUID_PLAN, _mapFilterCriteria.get(PARAMETER_UUID_PLAN));
        model.put(MARK_SELECTED_UUID_API, _mapFilterCriteria.get(PARAMETER_UUID_API));
        model.put(MARK_SELECTED_UUID_CLIENT, _mapFilterCriteria.get(PARAMETER_UUID_CLIENT));

        //exlude some filters from the returned list
        for(String exclusion: getExcludedSearchParameters()){
            _mapFilterCriteria.remove(exclusion);
        }
        addSearchParameters( model, _mapFilterCriteria ); // allow the persistence of search values in inputs search bar inputs
        model.put( MARK_SHOW_GENERATE_BUTTON, ( _configGeneratorService != null ) );
        model.put( MARK_ENVIRONMENT_LIST, environmentList );
        model.put(MARK_CLIENT_LIST, fullSubscriptionList.stream().map(Subscription::getClient).collect(Collectors.toList()).stream()
                .filter(distinctByKey(Client::getUuid))
                .collect(Collectors.toList()));
        model.put(MARK_PLAN_LIST, fullSubscriptionList.stream().map(Subscription::getPlan).collect(Collectors.toList()).stream()
                .filter(distinctByKey(Plan::getUuid))
                .collect(Collectors.toList()));

        model.put(MARK_API_LIST, fullSubscriptionList.stream().map(Subscription::getApi).collect(Collectors.toList()).stream()
                .filter(distinctByKey(Api::getUuid))
                .collect(Collectors.toList()));

        model.put( MARK_VIEW_FROM_CLIENT, Boolean.parseBoolean( Optional.ofNullable( request.getParameter( PARAMETER_VIEW_FROM_CLIENT ) ).orElse( "false" ) ) );

        return getPage( PROPERTY_PAGE_TITLE_MANAGE_SUBSCRIPTIONS, TEMPLATE_MANAGE_SUBSCRIPTIONS, model );

    }

    public static <T> Predicate<T> distinctByKey(
            Function<? super T, ?> keyExtractor) {

        Map<Object, Boolean> seen = new ConcurrentHashMap<>();
        return t -> seen.putIfAbsent(keyExtractor.apply(t), Boolean.TRUE) == null;
    }
    /**
     * Get Items from Ids list
     * 
     * @param listIds
     * @return the populated list of items corresponding to the id List
     */
    @Override
    List<Subscription> getItemsFromIds( List<String> listIds )
    {
        final List<Subscription> listSubscription = getService( ).getEntitiesListByIds( listIds );
        Comparator<Subscription> comparator = Comparator.comparingInt( notif -> listIds.indexOf( notif.getUuid( ) ) );
        if ( StringUtils.isBlank( _optionOrderBy ) )
        {
            // keep original order
            return listSubscription.stream( ).sorted( comparator ).collect( Collectors.toList( ) );
        }

        if ( "resource".equals( _optionOrderBy ) )
        {
            comparator = Comparator.comparing( Subscription::getResource, Comparator.comparing( Resource::getName ) );
        }
        if ( "environment".equals( _optionOrderBy ) )
        {
            comparator = Comparator.comparing( Subscription::getEnvironement, Comparator.comparing( Environement::getUuid ) );
        }
        if ( "api".equals( _optionOrderBy ) )
        {
            comparator = Comparator.comparing( sub -> sub.getResource().getApi(), Comparator.comparing( Api::getName ) );
        }
        if ( "client".equals( _optionOrderBy ) )
        {
            comparator = Comparator.comparing( Subscription::getClient, Comparator.comparing( Client::getName ) );
        }

        if ( getSortMode( ).equals( SORT_ATTRIBUTES_DESC ) )
        {
            comparator = comparator.reversed( );
        }
        return listSubscription.stream( ).sorted( comparator ).collect( Collectors.toList( ) );
    }

    @Override
    protected SubscriptionService getService( )
    {
        return SubscriptionService.getInstance( );
    }

    @Override
    int getPluginDefaultNumberOfItemPerPage( )
    {
        return AppPropertiesService.getPropertyInt( PROPERTY_DEFAULT_LIST_ITEM_PER_PAGE, 50 );
    }

    /**
     * reset the _listIdSubscriptions list
     */
    public void resetListId( )
    {
        _listIdSubscriptions = new ArrayList<>( );
    }

    /**
     * Returns the form to create a subscription
     *
     * @param request
     *            The Http request
     * @return the html code of the subscription form
     */
    @View( VIEW_CREATE_SUBSCRIPTION )
    public String getCreateSubscription( HttpServletRequest request )
    {
        _subscription = ( _subscription != null ) ? _subscription : new Subscription( );
        _subscription.setClient( new Client( ) );
        _subscription.setResource( new Resource( ) );

        String clientUuid = request.getParameter(PARAMETER_UUID_APPLICATION);
        String environementUuid = request.getParameter(PARAMETER_UUID_ENVIRONEMENT);
        String apiUuid = request.getParameter(PARAMETER_UUID_API);
        String planUuid = request.getParameter(PARAMETER_UUID_PLAN);
        Map<String, Object> model = getModel( );
        model.put(PARAMETER_UUID_APPLICATION,clientUuid );
        model.put(PARAMETER_UUID_ENVIRONEMENT,environementUuid );
        model.put(PARAMETER_UUID_API,apiUuid );
        model.put(PARAMETER_UUID_PLAN,planUuid );
        model.put( MARK_SUBSCRIPTION, _subscription );
        List<Environement> environements = EnvironementService.getInstance().getEntitiesListByIds(EnvironementService.getInstance().getIdEntitiesList());
        model.put( MARK_ENVIRONMENT_LIST, environements );
        model.put(MARK_CLIENT_LIST, ClientService.getInstance().getEntitiesListByIds(ClientService.getInstance().getIdEntitiesList()));

        if(clientUuid!=null && environementUuid!=null){
            List<Resource> resources = ResourceService.getInstance().getEntitiesListByIds(ResourceService.getInstance().getIdEntitiesList());
            List<Resource> environementResources = resources.stream()
                    .filter(resource -> resource.getEnvironement().getUuid().equals( environementUuid ) ).collect(Collectors.toList());
            Collection<Resource> uniqueByApi = environementResources
                    .stream()
                    .filter(resource -> resource.getApi() != null && !resource.getApi().getArchived())
                    .collect(Collectors.toMap(usr -> Set.of(usr.getApi().getUuid()), Function.identity(), (usr1, usr2) -> usr1))
                    .values();
            model.put( MARK_API_LIST, uniqueByApi.stream().map(resource -> resource.getApi()).collect(Collectors.toList()) );
            if(apiUuid!=null){
                List<Resource> environementAndApiResources = resources.stream()
                        .filter(resource -> resource.getApi() != null)
                        .filter(resource -> resource.getEnvironement().getUuid().equals( environementUuid ) && resource.getApi().getUuid().equals(apiUuid) ).collect(Collectors.toList());
                Collection<Resource> uniqueByPlan = environementAndApiResources
                        .stream()
                        .filter(resource -> resource.getPlan() != null)
                        .collect(Collectors.toMap(usr -> Set.of(usr.getPlan().getUuid()), Function.identity(), (usr1, usr2) -> usr1))
                        .values();
                model.put( MARK_PLAN_LIST, uniqueByPlan.stream().map(resource -> resource.getPlan()).collect(Collectors.toList()) );
            }
        }


        model.put( SecurityTokenService.MARK_TOKEN, SecurityTokenService.getInstance( ).getToken( request, ACTION_CREATE_SUBSCRIPTION ) );

        return getPage( PROPERTY_PAGE_TITLE_CREATE_SUBSCRIPTION, TEMPLATE_CREATE_SUBSCRIPTION, model );
    }

    /**
     * Process the data capture form of a new subscription
     *
     * @param request
     *            The Http Request
     * @return The Jsp URL of the process result
     * @throws AccessDeniedException
     */
    @Action( ACTION_CREATE_SUBSCRIPTION )
    public String doCreateSubscription( HttpServletRequest request ) throws AccessDeniedException
    {
        String clientUuid = request.getParameter(PARAMETER_UUID_APPLICATION);
        String environementUuid = request.getParameter(PARAMETER_UUID_ENVIRONEMENT);
        String apiUuid = request.getParameter(PARAMETER_UUID_API);
        String planUuid = request.getParameter(PARAMETER_UUID_PLAN);
        
        _subscription = ( _subscription != null ) ? _subscription : new Subscription( );
        _subscription.setClient( new Client( ) );
        _subscription.getClient().setUuid(clientUuid);
        _subscription.setEnvironement( new Environement( ) );
        _subscription.getEnvironement().setUuid(environementUuid);
        _subscription.setPlan( new Plan( ) );
        _subscription.getPlan().setUuid(planUuid);
        _subscription.setStatus(SubscriptionStatusEnum.NEW.name());

        if ( !SecurityTokenService.getInstance( ).validate( request, ACTION_CREATE_SUBSCRIPTION ) )
        {
            throw new AccessDeniedException( "Invalid security token" );
        }

        // Check constraints
        if ( clientUuid == null || environementUuid == null || apiUuid == null || planUuid == null )
        {
            return redirectView( request, VIEW_CREATE_SUBSCRIPTION );
        }

        // récupération des resources déjà souscrites
        List<String> idSubscriptionsByClient = SubscriptionService.getInstance().getIdSubscriptionsByClient(clientUuid);
        List<Subscription> existingClientSubscription  = SubscriptionService.getInstance().getEntitiesListByIds(idSubscriptionsByClient);

        // recuperation des resources à souscrire api/environement/plan
        List<Resource> fullResourceList = ResourceService.getInstance().getEntitiesListByIds(ResourceService.getInstance().getIdEntitiesList());
        Collection<Resource> resourceToProcess = fullResourceList
                .stream()
                .filter(resource -> resource.getPlan() != null)
                .filter(resource -> resource.getPlan().getUuid().equals(planUuid) && resource.getApi().getUuid().equals(apiUuid) && resource.getEnvironement().getUuid().equals(environementUuid))
                .collect(Collectors.toList());

        resourceToProcess.stream()
                .filter(resource -> existingClientSubscription.stream()
                        .noneMatch(subscription ->
                                Objects.equals(subscription.getApi().getUuid(), resource.getApi().getUuid())
                                && Objects.equals(subscription.getEnvironement().getUuid(), resource.getEnvironement().getUuid())
                                && Objects.equals(subscription.getPlan().getUuid(), resource.getPlan().getUuid())
                                && Objects.equals(subscription.getResource().getUuid(), resource.getUuid())
                        )
                )
                .forEach(resource -> {
                    _subscription.setResource(resource);
                    getService( ).create( _subscription, getUser( ).getEmail( ) );
                });

        resetListId( );

        return redirect( request, "ManageSubscriptions.jsp?infoMsg=" + INFO_SUBSCRIPTION_CREATED );
    }

    /**
     * Manages the removal form of a subscription whose identifier is in the http request
     *
     * @param request
     *            The Http request
     * @return the html code to confirm
     */
    @Action( ACTION_CONFIRM_REMOVE_SUBSCRIPTION )
    public String getConfirmRemoveSubscription( HttpServletRequest request )
    {
        String uuid = request.getParameter( PARAMETER_ID_SUBSCRIPTION );
        UrlItem url = new UrlItem( getActionUrl( ACTION_REMOVE_SUBSCRIPTION ) );
        url.addParameter( PARAMETER_ID_SUBSCRIPTION, uuid );

        String strMessageUrl = AdminMessageService.getMessageUrl( request, MESSAGE_CONFIRM_REMOVE_SUBSCRIPTION, url.getUrl( ), AdminMessage.TYPE_CONFIRMATION );

        return redirect( request, strMessageUrl );
    }

    /**
     * Handles the removal form of a subscription
     *
     * @param request
     *            The Http request
     * @return the jsp URL to display the form to manage subscriptions
     */
    @Action( ACTION_REMOVE_SUBSCRIPTION )
    public String doRemoveSubscription( HttpServletRequest request )
    {
        String uuid = request.getParameter( PARAMETER_ID_SUBSCRIPTION );
        Subscription subscription = getService().getEntitiesListByIds(Collections.singletonList(uuid)).stream().findFirst().orElse(null);
        if ( subscription == null || subscription.getResource( ) == null )
        {
            addError( ERROR_RESOURCE_NOT_FOUND );
            return redirectView( request, VIEW_MANAGE_SUBSCRIPTIONS );
        }
        List<Resource> resources = ResourceService.getInstance().getResourcesByAPIUiidPlanUuidEnvironementUUID(subscription.getResource().getApi().getUuid(),subscription.getResource().getPlan().getUuid(),subscription.getResource().getEnvironement().getUuid());

        List<String> clientResourceSubscriptionIds = null;
        for(Resource resource : resources){
            clientResourceSubscriptionIds = getService().getIdSubscriptionsByResourceAndEnvironementAndClient(resource.getUuid(), resource.getEnvironement().getUuid(),subscription.getClient().getUuid());
            for (String clientResourceSubscriptionId : clientResourceSubscriptionIds)
                getService( ).delete( clientResourceSubscriptionId, getUser( ).getEmail( ) );
        }
        // the published configuration still gives access to the client: the update action of the operations page removes it
        ApiService.getInstance( ).markDesynchronized( Collections.singletonList( subscription.getResource( ).getApi( ).getUuid( ) ), getUser( ).getEmail( ) );

        addInfo( INFO_SUBSCRIPTION_REMOVED, getLocale( ) );
        resetListId( );

        return redirect( request, "ManageSubscriptions.jsp?infoMsg=" + INFO_SUBSCRIPTION_REMOVED );
    }


}
