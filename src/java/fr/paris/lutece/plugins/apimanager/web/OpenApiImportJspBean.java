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
import fr.paris.lutece.plugins.apimanager.business.api.ApiHome;
import fr.paris.lutece.plugins.apimanager.business.api.ApiStatusEnum;
import fr.paris.lutece.plugins.apimanager.business.client.Client;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.instance.Instance;
import fr.paris.lutece.plugins.apimanager.business.plan.Plan;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceHome;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceVerbEnum;
import fr.paris.lutece.plugins.apimanager.business.subscription.Subscription;
import fr.paris.lutece.plugins.apimanager.business.subscription.SubscriptionHome;
import fr.paris.lutece.plugins.apimanager.business.subscription.SubscriptionStatusEnum;
import fr.paris.lutece.plugins.apimanager.service.ApiService;
import fr.paris.lutece.plugins.apimanager.service.EnvironementService;
import fr.paris.lutece.plugins.apimanager.service.InstanceService;
import fr.paris.lutece.plugins.apimanager.service.PlanService;
import fr.paris.lutece.plugins.apimanager.service.ResourceService;
import fr.paris.lutece.plugins.apimanager.service.SubscriptionService;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.Analysis;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.OperationResult;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.ResourceProposal;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.Status;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiOperation;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiReader;
import fr.paris.lutece.portal.service.admin.AccessDeniedException;
import fr.paris.lutece.portal.service.i18n.I18nService;
import fr.paris.lutece.portal.service.security.SecurityTokenService;
import fr.paris.lutece.portal.service.util.AppPropertiesService;
import fr.paris.lutece.portal.util.mvc.admin.MVCAdminJspBean;
import fr.paris.lutece.portal.util.mvc.admin.annotations.Controller;
import fr.paris.lutece.portal.util.mvc.commons.annotations.Action;
import fr.paris.lutece.portal.util.mvc.commons.annotations.View;
import fr.paris.lutece.portal.web.upload.MultipartHttpServletRequest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;

import org.apache.commons.fileupload.FileItem;
import org.apache.commons.lang3.StringUtils;

/**
 * OpenAPI import page, per API and environment (doc 10 of the APIM spec): the spec of the API compared with the configuration, routes
 * proposed for what it does not serve, groupings chosen by the administrator, then a preview with the coverage check before saving.
 */
@Controller( controllerJsp = "ManageOpenApiImport.jsp", controllerPath = "jsp/admin/plugins/apimanager/", right = RIGHT_MANAGEAPIS )
public class OpenApiImportJspBean extends MVCAdminJspBean
{
    private static final long serialVersionUID = 1L;

    private static final String TEMPLATE = "/admin/plugins/apimanager/api/manage_openapi_import.html";

    private static final String VIEW_IMPORT = "manageOpenApiImport";
    private static final String ACTION_ANALYZE = "analyzeOpenApi";
    private static final String ACTION_GROUP_PREFIX = "groupUnderPrefix";
    private static final String ACTION_RESET_GROUPS = "resetGroups";
    private static final String ACTION_PREVIEW = "previewImport";
    private static final String ACTION_BACK = "backToChoices";
    private static final String ACTION_SAVE = "saveImport";

    private static final String PARAMETER_ENVIRONMENT = "environment_uuid";
    private static final String PARAMETER_API = "api_uuid";
    private static final String PARAMETER_BASE_PATH = "base_path";
    private static final String PARAMETER_SPEC_FILE = "openapi_file";
    private static final String PARAMETER_PREFIX = "prefix";
    private static final String PARAMETER_PROPOSAL = "proposal_";
    private static final String PARAMETER_PLAN = "plan_";
    private static final String PARAMETER_ADD_VERB = "add_verb_";
    private static final String PARAMETER_INSTANCE = "instance_uuid";

    private static final String PROPERTY_PAGE_TITLE = "apimanager.manage_openapi_import.pageTitle";
    private static final String PROPERTY_TIMEOUT_SSE = "apimanager.openapi.import.requestTimeout.sse";
    private static final String PROPERTY_TIMEOUT_REST = "apimanager.openapi.import.requestTimeout.rest";

    private static final String ERROR_NO_SPEC = "apimanager.manage_openapi_import.error.noSpec";
    private static final String ERROR_SPEC = "apimanager.manage_openapi_import.error.spec";
    private static final String ERROR_NOTHING = "apimanager.manage_openapi_import.error.nothing";
    private static final String ERROR_INSTANCE = "apimanager.manage_openapi_import.error.instance";
    private static final String ERROR_PLAN = "apimanager.manage_openapi_import.error.plan";
    private static final String INFO_SAVED = "apimanager.manage_openapi_import.info.saved";
    private static final String PREFIX_STATUS = "apimanager.manage_openapi_import.status.";

    private static final ObjectMapper JSON = new ObjectMapper( );

    // state of the import, kept in the session between the steps
    private String _strEnvironmentUuid;
    private String _strApiUuid;
    private String _strBasePath = "";
    private Map<String, Object> _spec;
    private boolean _bUploadedSpec;
    private List<OpenApiOperation> _operations = new ArrayList<>( );
    private String _strBackendBasePath;
    private List<String> _warnings = new ArrayList<>( );
    private List<ResourceProposal> _proposals = new ArrayList<>( );
    private List<ResourceProposal> _initialProposals = new ArrayList<>( );
    private Map<Integer, String> _planChoices = new HashMap<>( );
    private Set<Integer> _selected = new HashSet<>( );
    private Set<String> _addVerbs = new HashSet<>( );
    private List<String> _instanceUuids = new ArrayList<>( );
    private boolean _bPreview;

    /**
     * The import page: choice of the environment, the API and the spec; then the analysis, the proposals and the preview.
     *
     * @param request
     *            the request
     * @return the page
     */
    @View( value = VIEW_IMPORT, defaultView = true )
    public String getManageOpenApiImport( final HttpServletRequest request )
    {
        final List<Environement> environments = getEnvironments( );
        final Environement environment = select( request.getParameter( PARAMETER_ENVIRONMENT ), _strEnvironmentUuid, environments, Environement::getUuid );
        final List<Api> apis = getApis( );
        final Api api = select( request.getParameter( PARAMETER_API ), _strApiUuid, apis, Api::getUuid );
        if ( environment == null || api == null || !environment.getUuid( ).equals( _strEnvironmentUuid ) || !api.getUuid( ).equals( _strApiUuid ) )
        {
            reset( );
        }
        final Map<String, Object> model = getModel( );
        model.put( "environment_list", environments );
        model.put( "api_list", apis );
        model.put( "base_path", _strBasePath );
        if ( environment != null && api != null )
        {
            model.put( "environment", environment );
            model.put( "api", api );
            model.put( "stored_spec", api.getOpenapi( ) != null && !api.getOpenapi( ).isEmpty( ) );
            model.put( "instance_list", getInstances( environment ) );
            if ( _spec != null )
            {
                final List<Resource> configured = getConfiguredResources( environment, api );
                final Analysis analysis = OpenApiImportService.getInstance( ).analyze( _operations, configured, api, _strBackendBasePath );
                model.put( "analysis", analysis );
                model.put( "status_counts", counts( analysis ) );
                model.put( "import_warnings", _warnings );
                model.put( "backend_base_path", _strBackendBasePath );
                model.put( "uploaded_spec", _bUploadedSpec );
                model.put( "proposals", _proposals );
                model.put( "plans", getPlans( environment ) );
                model.put( "plan_choices", indexMap( _planChoices ) );
                model.put( "selected", _selected.stream( ).sorted( ).map( String::valueOf ).collect( Collectors.toList( ) ) );
                model.put( "add_verbs", new ArrayList<>( _addVerbs ) );
                model.put( "instance_uuids", _instanceUuids );
                model.put( "missing_verbs", missingVerbs( analysis ) );
                if ( _bPreview )
                {
                    final List<Resource> result = buildResult( environment, api, configured );
                    final Analysis after = OpenApiImportService.getInstance( ).analyze( _operations, result, api, _strBackendBasePath );
                    model.put( "preview_remaining", after.getResults( ).stream( ).filter( r -> r.getStatus( ) != Status.SERVED )
                            .collect( Collectors.toList( ) ) );
                    model.put( "preview_counts", counts( after ) );
                    model.put( "preview_new", selectedProposals( ).stream( ).map( ResourceProposal::getResource ).collect( Collectors.toList( ) ) );
                    model.put( "preview_add_verbs", verbsToAdd( environment, api ).entrySet( ).stream( )
                            .collect( Collectors.toMap( e -> e.getKey( ).getName( ), e -> e.getValue( ).toString( ) ) ) );
                    model.put( "preview_clients", getApiClients( environment, api ).stream( ).map( Client::getName ).sorted( ).collect( Collectors.toList( ) ) );
                    model.put( "api_published", ApiStatusEnum.PUBLISHED.name( ).equals( api.getStatus( ) )
                            || ApiStatusEnum.DESYNCHRONIZED.name( ).equals( api.getStatus( ) ) );
                }
            }
        }
        model.put( "preview_mode", _bPreview );
        // labels of the statuses: Lutece localizes #i18n keys before FreeMarker runs, a key built in the template cannot be resolved
        final Map<String, String> labels = new LinkedHashMap<>( );
        for ( final String status : List.of( "SERVED", "MISSING_VERB", "OTHER_POLICY", "NOT_SERVED", "WRONG_BACKEND", "UNKNOWN_REWRITE", "UNUSED", "MULTIPLE" ) )
        {
            labels.put( status, I18nService.getLocalizedString( PREFIX_STATUS + status, getLocale( ) ) );
        }
        model.put( "status_labels", labels );
        model.put( SecurityTokenService.MARK_TOKEN, SecurityTokenService.getInstance( ).getToken( request, ACTION_SAVE ) );
        return getPage( PROPERTY_PAGE_TITLE, TEMPLATE, model );
    }

    /**
     * Reads the spec (the file sent, or the one stored on the API) and computes the proposals for what the configuration does not serve.
     *
     * @param request
     *            the request
     * @return the page
     */
    @Action( ACTION_ANALYZE )
    public String doAnalyze( final HttpServletRequest request )
    {
        reset( );
        final Environement environment = select( request.getParameter( PARAMETER_ENVIRONMENT ), null, getEnvironments( ), Environement::getUuid );
        final Api api = select( request.getParameter( PARAMETER_API ), null, getApis( ), Api::getUuid );
        if ( environment == null || api == null )
        {
            return redirectView( request, VIEW_IMPORT );
        }
        _strEnvironmentUuid = environment.getUuid( );
        _strApiUuid = api.getUuid( );
        _strBasePath = StringUtils.trimToEmpty( request.getParameter( PARAMETER_BASE_PATH ) );
        try
        {
            final FileItem file = request instanceof MultipartHttpServletRequest ? ( (MultipartHttpServletRequest) request ).getFile( PARAMETER_SPEC_FILE ) : null;
            if ( file != null && file.getSize( ) > 0 )
            {
                _spec = JSON.readValue( file.getString( StandardCharsets.UTF_8.name( ) ), new TypeReference<Map<String, Object>>( )
                {
                } );
                _bUploadedSpec = true;
            }
            else if ( api.getOpenapi( ) != null && !api.getOpenapi( ).isEmpty( ) )
            {
                _spec = api.getOpenapi( );
            }
            else
            {
                addError( ERROR_NO_SPEC, getLocale( ) );
                return redirect( request, VIEW_IMPORT, parameters( ) );
            }
            _operations = OpenApiReader.read( _spec, _strBasePath );
        }
        catch( final IOException | IllegalArgumentException e )
        {
            _spec = null;
            addError( I18nService.getLocalizedString( ERROR_SPEC, new Object [ ] { e.getMessage( ) }, getLocale( ) ) );
            return redirect( request, VIEW_IMPORT, parameters( ) );
        }
        _strBackendBasePath = OpenApiReader.getBackendBasePath( _spec, _strBasePath );
        final List<Resource> configured = getConfiguredResources( environment, api );
        final Analysis analysis = OpenApiImportService.getInstance( ).analyze( _operations, configured, api, _strBackendBasePath );

        // a route for what no route serves, and for what a route of another nature serves (SSE operation under a REST prefix);
        // the methods of one path grouped (no route takes more than the operations of the spec)
        final List<OpenApiOperation> toRoute = analysis.getResults( ).stream( )
                .filter( r -> r.getStatus( ) == Status.NOT_SERVED || r.getStatus( ) == Status.OTHER_POLICY ).map( OperationResult::getOperation )
                .collect( Collectors.toList( ) );
        final Set<String> names = ResourceService.getInstance( ).getResourcesByEnvironementUuid( environment.getUuid( ) ).stream( ).map( Resource::getName )
                .collect( Collectors.toCollection( HashSet::new ) );
        _proposals = OpenApiImportService.getInstance( ).groupVerbs(
                OpenApiImportService.getInstance( ).translate( toRoute, api, environment, _strBackendBasePath, names, _warnings ) );
        _initialProposals = new ArrayList<>( _proposals );
        initChoices( environment );
        _instanceUuids = defaultInstances( environment, configured );
        return redirect( request, VIEW_IMPORT, parameters( ) );
    }

    /**
     * Groups the proposed routes under a path prefix: one REGEX route prefix(/.*)?$, the SSE operations kept apart.
     *
     * @param request
     *            the request
     * @return the page
     */
    @Action( ACTION_GROUP_PREFIX )
    public String doGroupUnderPrefix( final HttpServletRequest request )
    {
        readChoices( request );
        final Environement environment = currentEnvironment( );
        if ( environment != null )
        {
            _proposals = OpenApiImportService.getInstance( ).groupUnderPrefix( _proposals, request.getParameter( PARAMETER_PREFIX ), _strBackendBasePath );
            initChoices( environment );
        }
        return redirect( request, VIEW_IMPORT, parameters( ) );
    }

    /**
     * Goes back to the proposals computed by the analysis, without the prefix groupings.
     *
     * @param request
     *            the request
     * @return the page
     */
    @Action( ACTION_RESET_GROUPS )
    public String doResetGroups( final HttpServletRequest request )
    {
        final Environement environment = currentEnvironment( );
        if ( environment != null )
        {
            _proposals = new ArrayList<>( _initialProposals );
            initChoices( environment );
        }
        return redirect( request, VIEW_IMPORT, parameters( ) );
    }

    /**
     * The configuration that would result from the choices, with the coverage check, before saving.
     *
     * @param request
     *            the request
     * @return the page
     */
    @Action( ACTION_PREVIEW )
    public String doPreview( final HttpServletRequest request )
    {
        readChoices( request );
        if ( _selected.isEmpty( ) && _addVerbs.isEmpty( ) )
        {
            addError( ERROR_NOTHING, getLocale( ) );
        }
        else if ( !_selected.isEmpty( ) && _instanceUuids.isEmpty( ) )
        {
            addError( ERROR_INSTANCE, getLocale( ) );
        }
        else if ( _selected.stream( ).anyMatch( i -> StringUtils.isEmpty( _planChoices.get( i ) ) ) )
        {
            addError( ERROR_PLAN, getLocale( ) );
        }
        else
        {
            _bPreview = true;
        }
        return redirect( request, VIEW_IMPORT, parameters( ) );
    }

    /**
     * Back from the preview to the choices.
     *
     * @param request
     *            the request
     * @return the page
     */
    @Action( ACTION_BACK )
    public String doBack( final HttpServletRequest request )
    {
        _bPreview = false;
        return redirect( request, VIEW_IMPORT, parameters( ) );
    }

    /**
     * Saves the previewed choices: new routes (with the clients already subscribed to the API on the environment, as when a resource is
     * added in the API wizard) and methods added to existing routes. A published API becomes desynchronized: the update action of the
     * operations page publishes.
     *
     * @param request
     *            the request
     * @return the page
     * @throws AccessDeniedException
     *             if the security token is invalid
     */
    @Action( ACTION_SAVE )
    public String doSave( final HttpServletRequest request ) throws AccessDeniedException
    {
        if ( !SecurityTokenService.getInstance( ).validate( request, ACTION_SAVE ) )
        {
            throw new AccessDeniedException( "Invalid security token" );
        }
        final Environement environment = currentEnvironment( );
        final Api api = ApiHome.findByPrimaryKey( Objects.toString( _strApiUuid, "" ) ).orElse( null );
        if ( !_bPreview || environment == null || api == null )
        {
            return redirectView( request, VIEW_IMPORT );
        }
        final String user = getUser( ).getEmail( );
        final List<Client> clients = getApiClients( environment, api );
        final List<Instance> instances = InstanceService.getInstance( ).getEntitiesListByIds( _instanceUuids );
        final Map<String, Plan> plans = getPlans( environment ).stream( ).collect( Collectors.toMap( Plan::getUuid, p -> p ) );
        int created = 0;
        for ( final ResourceProposal proposal : selectedProposals( ) )
        {
            final Resource resource = proposal.getResource( );
            resource.setApi( api );
            resource.setEnvironement( environment );
            resource.setPlan( plans.get( _planChoices.get( _proposals.indexOf( proposal ) ) ) );
            resource.setRequestTimeout( AppPropertiesService.getPropertyInt( proposal.isSse( ) ? PROPERTY_TIMEOUT_SSE : PROPERTY_TIMEOUT_REST,
                    proposal.isSse( ) ? 300000 : 30000 ) );
            ResourceService.getInstance( ).create( resource, user );
            instances.forEach( instance -> ResourceHome.linkInstance( resource, instance.getUuid( ) ) );
            for ( final Client client : clients )
            {
                final Subscription subscription = new Subscription( );
                subscription.setApi( api );
                subscription.setResource( resource );
                subscription.setEnvironement( environment );
                subscription.setPlan( resource.getPlan( ) );
                subscription.setClient( client );
                subscription.setStatus( SubscriptionStatusEnum.NEW.name( ) );
                SubscriptionService.getInstance( ).create( subscription, user );
            }
            created++;
        }
        int updated = 0;
        for ( final Map.Entry<Resource, EnumSet<ResourceVerbEnum>> entry : verbsToAdd( environment, api ).entrySet( ) )
        {
            final Resource resource = entry.getKey( );
            final EnumSet<ResourceVerbEnum> verbs = EnumSet.copyOf( resource.getVerbs( ) );
            verbs.addAll( entry.getValue( ) );
            resource.setVerbs( verbs );
            ResourceService.getInstance( ).update( resource, user );
            updated++;
        }
        if ( _bUploadedSpec )
        {
            // the spec sent becomes the one of the API: the next import, and the coverage check, compare with it
            api.setOpenapi( _spec );
            ApiHome.update( api );
        }
        if ( ( created > 0 || updated > 0 ) && ApiStatusEnum.PUBLISHED.name( ).equals( api.getStatus( ) ) )
        {
            ApiService.getInstance( ).markDesynchronized( List.of( api.getUuid( ) ), user );
        }
        addInfo( I18nService.getLocalizedString( INFO_SAVED, new Object [ ] { created, updated, api.getName( ), environment.getName( ) }, getLocale( ) ) );
        final Map<String, String> parameters = parameters( );
        reset( );
        return redirect( request, VIEW_IMPORT, parameters );
    }

    // --- choices

    private void initChoices( final Environement environment )
    {
        final List<Plan> plans = getPlans( environment );
        _planChoices.clear( );
        _selected.clear( );
        for ( int i = 0; i < _proposals.size( ); i++ )
        {
            final List<Plan> candidates = OpenApiImportService.getInstance( ).candidatePlans( plans, environment, _proposals.get( i ).isSse( ) );
            // one candidate: preselected; several: the administrator chooses. Always confirmed by the preview before saving
            _planChoices.put( i, candidates.size( ) == 1 ? candidates.get( 0 ).getUuid( ) : "" );
            _selected.add( i );
        }
        _bPreview = false;
    }

    private void readChoices( final HttpServletRequest request )
    {
        _selected.clear( );
        for ( int i = 0; i < _proposals.size( ); i++ )
        {
            if ( request.getParameter( PARAMETER_PROPOSAL + i ) != null )
            {
                _selected.add( i );
            }
            final String plan = request.getParameter( PARAMETER_PLAN + i );
            if ( plan != null )
            {
                _planChoices.put( i, plan );
            }
        }
        _addVerbs = request.getParameterMap( ).keySet( ).stream( ).filter( k -> k.startsWith( PARAMETER_ADD_VERB ) )
                .map( k -> k.substring( PARAMETER_ADD_VERB.length( ) ) ).collect( Collectors.toSet( ) );
        final String [ ] instances = request.getParameterValues( PARAMETER_INSTANCE );
        _instanceUuids = instances == null ? new ArrayList<>( ) : List.of( instances );
        _bPreview = false;
    }

    private List<ResourceProposal> selectedProposals( )
    {
        final List<ResourceProposal> list = new ArrayList<>( );
        for ( int i = 0; i < _proposals.size( ); i++ )
        {
            if ( _selected.contains( i ) )
            {
                list.add( _proposals.get( i ) );
            }
        }
        return list;
    }

    /** the configuration after the choices: configured resources, methods added, selected proposals with their plan */
    private List<Resource> buildResult( final Environement environment, final Api api, final List<Resource> configured )
    {
        final Map<String, Plan> plans = getPlans( environment ).stream( ).collect( Collectors.toMap( Plan::getUuid, p -> p ) );
        final Map<Resource, EnumSet<ResourceVerbEnum>> added = verbsToAdd( environment, api );
        final List<Resource> result = new ArrayList<>( );
        for ( final Resource resource : configured )
        {
            final EnumSet<ResourceVerbEnum> extra = added.entrySet( ).stream( ).filter( e -> e.getKey( ).getUuid( ).equals( resource.getUuid( ) ) )
                    .map( Map.Entry::getValue ).findFirst( ).orElse( null );
            if ( extra == null )
            {
                result.add( resource );
            }
            else
            {
                final Resource copy = ResourceHome.findByPrimaryKey( resource.getUuid( ) ).orElse( resource );
                copy.setApi( api );
                final EnumSet<ResourceVerbEnum> verbs = EnumSet.copyOf( resource.getVerbs( ) );
                verbs.addAll( extra );
                copy.setVerbs( verbs );
                result.add( copy );
            }
        }
        for ( final ResourceProposal proposal : selectedProposals( ) )
        {
            proposal.getResource( ).setPlan( plans.get( _planChoices.get( _proposals.indexOf( proposal ) ) ) );
            result.add( proposal.getResource( ) );
        }
        return result;
    }

    /** the methods to add to existing routes, chosen among the MISSING_VERB operations: key "resourceUuid:METHOD" */
    private Map<Resource, EnumSet<ResourceVerbEnum>> verbsToAdd( final Environement environment, final Api api )
    {
        final Map<String, Resource> byUuid = getConfiguredResources( environment, api ).stream( ).collect( Collectors.toMap( Resource::getUuid, r -> r ) );
        final Map<Resource, EnumSet<ResourceVerbEnum>> added = new LinkedHashMap<>( );
        for ( final String key : _addVerbs )
        {
            final String uuid = StringUtils.substringBeforeLast( key, ":" );
            final String verb = StringUtils.substringAfterLast( key, ":" );
            final Resource resource = byUuid.get( uuid );
            if ( resource != null && EnumSet.allOf( ResourceVerbEnum.class ).stream( ).anyMatch( v -> v.name( ).equals( verb ) ) )
            {
                added.computeIfAbsent( resource, r -> EnumSet.noneOf( ResourceVerbEnum.class ) ).add( ResourceVerbEnum.valueOf( verb ) );
            }
        }
        return added;
    }

    /** the MISSING_VERB operations grouped by route and method: key "resourceUuid:METHOD" -> operations */
    private static Map<String, List<OperationResult>> missingVerbs( final Analysis analysis )
    {
        final Map<String, List<OperationResult>> map = new LinkedHashMap<>( );
        for ( final OperationResult result : analysis.get( Status.MISSING_VERB ) )
        {
            map.computeIfAbsent( result.getResource( ).getUuid( ) + ":" + result.getOperation( ).getMethod( ), k -> new ArrayList<>( ) ).add( result );
        }
        return map;
    }

    private static Map<String, Long> counts( final Analysis analysis )
    {
        final Map<String, Long> counts = new LinkedHashMap<>( );
        for ( final Status status : Status.values( ) )
        {
            counts.put( status.name( ), (long) analysis.get( status ).size( ) );
        }
        counts.put( "UNUSED", (long) analysis.getUnused( ).size( ) );
        counts.put( "MULTIPLE", analysis.getResults( ).stream( ).filter( r -> !r.getOthers( ).isEmpty( ) ).count( ) );
        return counts;
    }

    private static Map<String, String> indexMap( final Map<Integer, String> map )
    {
        return map.entrySet( ).stream( ).collect( Collectors.toMap( e -> String.valueOf( e.getKey( ) ), e -> Objects.toString( e.getValue( ), "" ) ) );
    }

    private void reset( )
    {
        _spec = null;
        _bUploadedSpec = false;
        _operations = new ArrayList<>( );
        _warnings = new ArrayList<>( );
        _proposals = new ArrayList<>( );
        _initialProposals = new ArrayList<>( );
        _planChoices = new HashMap<>( );
        _selected = new HashSet<>( );
        _addVerbs = new HashSet<>( );
        _instanceUuids = new ArrayList<>( );
        _bPreview = false;
    }

    private Map<String, String> parameters( )
    {
        final Map<String, String> parameters = new HashMap<>( );
        if ( _strEnvironmentUuid != null )
        {
            parameters.put( PARAMETER_ENVIRONMENT, _strEnvironmentUuid );
        }
        if ( _strApiUuid != null )
        {
            parameters.put( PARAMETER_API, _strApiUuid );
        }
        return parameters;
    }

    // --- data

    private Environement currentEnvironment( )
    {
        return getEnvironments( ).stream( ).filter( e -> e.getUuid( ).equals( _strEnvironmentUuid ) ).findFirst( ).orElse( null );
    }

    private static <T> T select( final String strRequested, final String strCurrent, final List<T> list, final java.util.function.Function<T, String> uuid )
    {
        final String wanted = StringUtils.isNotEmpty( strRequested ) ? strRequested : strCurrent;
        return list.stream( ).filter( t -> uuid.apply( t ).equals( wanted ) ).findFirst( ).orElse( null );
    }

    private static List<Environement> getEnvironments( )
    {
        final EnvironementService service = EnvironementService.getInstance( );
        return service.getEntitiesListByIds( service.getIdEntitiesList( ) ).stream( ).sorted( Comparator.comparing( Environement::getName ) )
                .collect( Collectors.toList( ) );
    }

    private static List<Api> getApis( )
    {
        final ApiService service = ApiService.getInstance( );
        return service.getEntitiesListByIds( service.getIdEntitiesList( Map.of( ), null, null ) ).stream( ).filter( api -> !api.getArchived( ) )
                .sorted( Comparator.comparing( Api::getName, String.CASE_INSENSITIVE_ORDER ).thenComparing( Api::getVersion ) ).collect( Collectors.toList( ) );
    }

    private static List<Plan> getPlans( final Environement environment )
    {
        final PlanService service = PlanService.getInstance( );
        return service.getEntitiesListByIds( service.getIdEntitiesList( Map.of( ), null, null ) ).stream( )
                .filter( plan -> plan.getAvailableEnvironments( ) == null || plan.getAvailableEnvironments( ).contains( environment.getName( ) ) )
                .sorted( Comparator.comparing( Plan::getName ) ).collect( Collectors.toList( ) );
    }

    private static List<Instance> getInstances( final Environement environment )
    {
        return InstanceService.getInstance( ).getEntitiesListByIds( InstanceService.getInstance( ).getIdInstancesListLinkedToEnvironementUuid( environment.getUuid( ) ) );
    }

    /** the instances already used by the routes of the API on the environment */
    private static List<String> defaultInstances( final Environement environment, final List<Resource> configured )
    {
        final Set<String> used = new HashSet<>( );
        configured.forEach( r -> used.addAll( InstanceService.getInstance( ).getIdInstancesListLinkedToResourceUuid( r.getUuid( ) ) ) );
        final List<Instance> instances = getInstances( environment );
        return instances.stream( ).map( Instance::getUuid ).filter( used::contains ).collect( Collectors.toList( ) );
    }

    /** the resources of the API on the environment, with their API */
    private static List<Resource> getConfiguredResources( final Environement environment, final Api api )
    {
        final List<Resource> resources = ResourceService.getInstance( ).getResourcesByAPIUiidPlanUuidEnvironementUUID( api.getUuid( ), null,
                environment.getUuid( ) );
        resources.forEach( r -> r.setApi( api ) );
        return resources;
    }

    /** the clients subscribed to the API on the environment (active subscriptions, clients not archived) */
    private static List<Client> getApiClients( final Environement environment, final Api api )
    {
        final Map<String, Client> clients = new LinkedHashMap<>( );
        for ( final Subscription subscription : SubscriptionHome.getIdSubscriptionsByApiAndEnv( api.getUuid( ), environment.getUuid( ) ) )
        {
            if ( !subscription.getArchived( ) && subscription.getClient( ) != null && !subscription.getClient( ).getArchived( ) )
            {
                clients.putIfAbsent( subscription.getClient( ).getUuid( ), subscription.getClient( ) );
            }
        }
        return new ArrayList<>( clients.values( ) );
    }
}
