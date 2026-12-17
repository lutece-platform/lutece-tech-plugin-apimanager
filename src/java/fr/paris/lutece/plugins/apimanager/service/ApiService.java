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
package fr.paris.lutece.plugins.apimanager.service;

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.api.ApiHome;
import fr.paris.lutece.plugins.apimanager.business.api.ApiStatusEnum;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.history.HistoryTypeEnum;
import fr.paris.lutece.plugins.apimanager.business.instance.Instance;
import fr.paris.lutece.plugins.apimanager.business.instance.InstanceHome;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceHome;
import fr.paris.lutece.plugins.apimanager.business.subscription.Subscription;
import fr.paris.lutece.plugins.apimanager.business.subscription.SubscriptionStatusEnum;
import fr.paris.lutece.plugins.apimanager.service.generator.IConfigGeneratorService;
import fr.paris.lutece.portal.service.util.AppLogService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class ApiService extends AbstractService<Api>
{

    private static ApiService _instance;


    private ApiService( )
    {
    }

    public static ApiService getInstance( )
    {
        if ( _instance == null )
        {
            _instance = new ApiService( );
        }
        return _instance;
    }

    @Override
    public void create( final Api entity, final String user )
    {
        final String uuid = ApiHome.create( entity ).getUuid( );
        entity.setUuid(uuid);
        for (Environement env : entity.getEnvironementList()){
            for(Resource resource : env.getResourceList()){
                resource.setApi(entity);
                ResourceService.getInstance().create(resource, user);
                if( resource.getInstances() != null){
                    for(Instance instance : resource.getInstances()){
                        ResourceHome.linkInstance(resource, instance.getUuid());
                    }
                }
            }
        }

        this.addNewHistory( uuid, HistoryTypeEnum.CREATE, user, "API " + entity.getName( ) );
    }


    public void updateStatus( final String apiUuid, final String status, final String user )
    {
        Api api = ApiHome.findByPrimaryKey(apiUuid).orElse(null);
        ApiHome.updateStatus(apiUuid,status);
        this.addNewHistory( apiUuid, HistoryTypeEnum.UPDATE, user, (api!=null?"API "+api.getName():apiUuid) );
    }

    @Override
    public void update( final Api entity, final String user )
    {
        ApiHome.update( entity );
        if(entity.getEnvironementList() != null){
            for (Environement env : entity.getEnvironementList()){
                // retrieve current resource list to find deleted ones
                List<Resource> currentResources = ResourceService.getInstance().getResourcesByAPIUiidPlanUuidEnvironementUUID(entity.getUuid(), null, env.getUuid());
                // check if some subscriptions have been deleted
                // compare the new edition with the current stored resource list
                List<String> currentResourcesUuids = currentResources.stream().map(Resource::getUuid).collect(Collectors.toList());
                currentResourcesUuids.removeAll(env.getResourceList().stream().map(Resource::getUuid).collect(Collectors.toList()));
                for(String ressourceUuid : currentResourcesUuids){
                    ResourceService.getInstance().delete(ressourceUuid,user);
                }
                // the route of a deleted resource stays published until the update action of the operations page removes it
                if (!currentResourcesUuids.isEmpty()) {
                    markDesynchronized(List.of(entity.getUuid()), user);
                }

                for(Resource resource : env.getResourceList()){
                    resource.setApi(entity);
                    if(resource.getUuid() != null && !resource.getUuid().isEmpty()){
                        ResourceService.getInstance().update(resource, user);
                    }else{
                        ResourceService.getInstance().create(resource, user);
                    }
                    //clean previous link
                    ResourceHome.removeInstanceLinks(resource);
                    if( resource.getInstances() != null){
                        for(Instance instance : resource.getInstances()){
                            ResourceHome.linkInstance(resource, instance.getUuid());
                        }
                    }
                }
            }
        }

        this.addNewHistory( entity.getUuid( ), HistoryTypeEnum.UPDATE, user, "API " + entity.getName( ) );
    }

    /**
     * The delete function is not available for API. This method performs the archive action. You shouldn't use this method.
     * 
     * @param uuid
     *            the api uuid
     * @param user
     *            the user
     * @see ApiService#archive(String, String)
     */
    @Deprecated
    @Override
    public void delete( final String uuid, final String user )
    {
        Api api = ApiHome.findByPrimaryKey(uuid).orElse(null);
        this.archive( uuid, user );
        this.addNewHistory( uuid, HistoryTypeEnum.ARCHIVE, user, "API " + (api != null ? api.getName( ):uuid) );
    }

    @Override
    public List<String> getIdEntitiesList( final Map<String, String> mapFilterCriteria, final String columnToOrder, final String orderBy )
    {
        return ApiHome.getIdApisList( mapFilterCriteria, columnToOrder, orderBy );
    }

    @Override
    public List<Api> getEntitiesListByIds( final List<String> listIds )
    {
        return ApiHome.getApisListByIds( listIds );
    }

    /**
     * Load the uuid of all APIs that are NOT linked to the specified instance UUID, and returns them as a list
     * 
     * @param instanceUuid
     *            the instance uuid
     * @return the list which contains the uuid of all the APIs
     */
    public List<String> getIdApisListNotLinkedToInstanceUuid( final String instanceUuid )
    {
        return ApiHome.getIdApisListNotLinkedToInstanceUuid( instanceUuid );
    }

    /**
     * Load the uuid of all APIs that are linked to the specified instance UUID, and returns them as a list
     * 
     * @param instanceUuid
     *            the instance uuid
     * @return the list which contains the uuid of all the APIs
     */
    public List<String> getIdApisListLinkedToInstanceUuid( final String instanceUuid )
    {
        return ApiHome.getIdApisListLinkedToInstanceUuid( instanceUuid );
    }


    /**
     * Link the specified API to the specified instance UUID.
     * 
     * @param api
     *            the API
     * @param instanceUuid
     *            the instance UUID
     * @param user
     *            the user
     */
    public void linkInstance( final Api api, final String instanceUuid, final String user )
    {
        ApiHome.linkInstance( api, instanceUuid );
        Instance instance = InstanceHome.findByPrimaryKey(instanceUuid).orElse(null);
        this.addNewHistory( api.getUuid( ), HistoryTypeEnum.UPDATE, user, "API " + api.getName( ) );
        this.addNewHistory( instanceUuid, HistoryTypeEnum.UPDATE, user,"INSTANCE " + (instance != null?instance.getName() : instanceUuid) );
    }

    /**
     * archives an API
     * 
     * @param uuid
     *            the api uuid
     * @param user
     *            the user
     */
    public void archive( final String uuid, final String user )
    {
        ApiHome.findByPrimaryKey( uuid ).ifPresent( api -> {
            api.setArchived( true );
            ApiHome.update( api );
            this.addNewHistory( uuid, HistoryTypeEnum.ARCHIVE, user, "API " + api.getName( ) );
        } );

    }


    /**
     * Statuses from which an API can be unpublished: its configuration may be published, completely or partly. UNPUBLISHING and
     * UNPUBLISH_ERROR allow to retry an unpublication that did not finish.
     */
    private static final Set<String> UNPUBLISHABLE_STATUSES = Set.of( ApiStatusEnum.PUBLISHED.name( ), ApiStatusEnum.DESYNCHRONIZED.name( ),
            ApiStatusEnum.UNPUBLISHING.name( ), ApiStatusEnum.UNPUBLISH_ERROR.name( ) );

    /**
     * Statuses from which a publication must also remove the routes of the resources that have no subscriber left: the API was
     * already published, completely or partly.
     */
    private static final Set<String> RESYNC_STATUSES = Set.of( ApiStatusEnum.DESYNCHRONIZED.name( ), ApiStatusEnum.PUBLISH_ERROR.name( ) );

    /**
     * Statuses of the APIs whose routes must stay in the published configuration, for their resources that have subscribers.
     */
    private static final Set<String> ROUTED_STATUSES = Set.of( ApiStatusEnum.PUBLISHED.name( ), ApiStatusEnum.DESYNCHRONIZED.name( ),
            ApiStatusEnum.PUBLISHING.name( ), ApiStatusEnum.PUBLISH_ERROR.name( ) );

    /**
     * Statuses of the APIs whose configuration may be published, completely or partly: such an API must be unpublished before it is
     * archived.
     */
    private static final Set<String> DEPLOYED_STATUSES = Set.of( ApiStatusEnum.PUBLISHED.name( ), ApiStatusEnum.DESYNCHRONIZED.name( ),
            ApiStatusEnum.PUBLISHING.name( ), ApiStatusEnum.UNPUBLISHING.name( ), ApiStatusEnum.PUBLISH_ERROR.name( ),
            ApiStatusEnum.UNPUBLISH_ERROR.name( ) );

    /**
     * @param api
     *            the api
     * @return true if the configuration of the api may be published, completely or partly
     */
    public boolean isDeployed( final Api api )
    {
        return api.getStatus( ) != null && DEPLOYED_STATUSES.contains( api.getStatus( ) );
    }

    /**
     * Aligns the published gateway configuration of all the environments with the APIM: only the routes of the resources that have
     * subscribers, in the APIs that are published, stay in the repository.
     *
     * @param configGeneratorService
     *            the configuration generator
     * @param comment
     *            the comment of the change
     * @param user
     *            the user
     */
    private void alignPublishedResources( final IConfigGeneratorService configGeneratorService, final String comment, final String user )
    {
        final List<Resource> expectedResources = new ArrayList<>( );
        for ( final Api api : ApiHome.getApisList( ) )
        {
            if ( api.getArchived( ) || !ROUTED_STATUSES.contains( api.getStatus( ) ) )
            {
                continue;
            }
            for ( final Resource resource : ResourceService.getInstance( ).getResourcesByApiUuid( api.getUuid( ) ) )
            {
                if ( !getActiveSubscriptionsByResource( resource.getUuid( ) ).isEmpty( ) )
                {
                    expectedResources.add( resource );
                }
            }
        }
        final List<Environement> environments = EnvironementService.getInstance( )
                .getEntitiesListByIds( EnvironementService.getInstance( ).getIdEntitiesList( ) );
        configGeneratorService.alignResources( expectedResources, environments, comment, user );
    }

    /**
     * Marks the published APIs as desynchronized: their published configuration no longer matches their subscriptions, and the
     * update action of the operations page will align it.
     *
     * @param apiUuids
     *            the apis uuids
     * @param user
     *            the user
     */
    public void markDesynchronized( final Collection<String> apiUuids, final String user )
    {
        for ( final String apiUuid : apiUuids )
        {
            ApiHome.findByPrimaryKey( apiUuid )
                    .filter( api -> ApiStatusEnum.PUBLISHED.name( ).equals( api.getStatus( ) ) )
                    .ifPresent( api -> updateStatus( apiUuid, ApiStatusEnum.DESYNCHRONIZED.name( ), user ) );
        }
    }

    /**
     * @param resource
     *            the resource
     * @return true if the route of the resource is in the published configuration: its API is published and it has subscribers
     */
    public boolean isRouted( final Resource resource )
    {
        return resource.getApi( ) != null && !resource.getApi( ).getArchived( ) && ROUTED_STATUSES.contains( resource.getApi( ).getStatus( ) )
                && !getActiveSubscriptionsByResource( resource.getUuid( ) ).isEmpty( );
    }

    /**
     * Returns the subscriptions of a resource that give access to it: archived subscriptions and subscriptions of archived clients
     * are left out.
     *
     * @param resourceUuid
     *            the resource uuid
     * @return the active subscriptions
     */
    public List<Subscription> getActiveSubscriptionsByResource( final String resourceUuid )
    {
        final List<String> ids = SubscriptionService.getInstance( ).getIdSubscriptionsByResource( resourceUuid );
        if ( ids.isEmpty( ) )
        {
            return new ArrayList<>( );
        }
        return SubscriptionService.getInstance( ).getEntitiesListByIds( ids ).stream( )
                .filter( sub -> !sub.getArchived( ) && sub.getClient( ) != null && !sub.getClient( ).getArchived( ) )
                .collect( Collectors.toList( ) );
    }

    /**
     * unpublish APIs: removes the gateway configuration of all the resources of each API, whatever their subscribers.
     *
     * @param apiUuids
     *            the apis uuids
     * @param email
     *            the user email
     * @param configGeneratorService
     *            the configuration generator
     */
    public void unpublish( final List<String> apiUuids, final String email, final IConfigGeneratorService configGeneratorService )
    {
        for ( final String apiUuid : apiUuids )
        {
            final Api api = ApiHome.findByPrimaryKey( apiUuid ).orElse( null );
            if ( api == null || !UNPUBLISHABLE_STATUSES.contains( api.getStatus( ) ) )
            {
                continue;
            }

            final List<Resource> resources = ResourceService.getInstance( ).getResourcesByApiUuid( apiUuid );

            addNewHistory( api.getUuid( ), HistoryTypeEnum.UNPUBLISH, email, "API " + api.getName( ) );
            api.setStatus( ApiStatusEnum.UNPUBLISHING.name( ) );
            ApiService.getInstance( ).update( api, email );

            try
            {
                if ( !resources.isEmpty( ) )
                {
                    configGeneratorService.deleteResources( resources, "Suppression des routes de l'api " + api.getName( ), email );
                }
                alignPublishedResources( configGeneratorService, "Alignement des routes après dépublication de l'api " + api.getName( ), email );
                ApiService.getInstance( ).updateStatus( apiUuid, ApiStatusEnum.UNPUBLISHED.name( ), email );
                for ( final Resource resource : resources )
                {
                    for ( final Subscription sub : getActiveSubscriptionsByResource( resource.getUuid( ) ) )
                    {
                        sub.setStatus( SubscriptionStatusEnum.UNPUBLISHED.name( ) );
                        SubscriptionService.getInstance( ).update( sub, email );
                    }
                }
            }
            catch( final Exception e )
            {
                AppLogService.error( "Unpublication of api " + apiUuid + " failed", e );
                ApiService.getInstance( ).updateStatus( apiUuid, ApiStatusEnum.UNPUBLISH_ERROR.name( ), email );
            }
        }
    }

    /**
     * publish APIs, or align the published configuration of desynchronized APIs: the routes of the resources that have subscribers
     * are generated with their current subscribers, then the repository is aligned with the APIM (routes without subscriber, of
     * deleted resources, of unpublished or archived APIs are removed).
     *
     * @param apiUuids
     *            the apis uuids
     * @param email
     *            the user email
     * @param configGeneratorService
     *            the configuration generator
     */
    public void publish( final List<String> apiUuids, final String email, final IConfigGeneratorService configGeneratorService )
    {
        for ( final String apiUuid : apiUuids )
        {
            final Api api = ApiHome.findByPrimaryKey( apiUuid ).orElse( null );
            if ( api == null || ApiStatusEnum.PUBLISHED.name( ).equals( api.getStatus( ) ) )
            {
                continue;
            }
            final boolean resync = RESYNC_STATUSES.contains( api.getStatus( ) );

            final List<Subscription> subscriptions = new ArrayList<>( );
            for ( final Resource resource : ResourceService.getInstance( ).getResourcesByApiUuid( apiUuid ) )
            {
                subscriptions.addAll( getActiveSubscriptionsByResource( resource.getUuid( ) ) );
            }

            if ( subscriptions.isEmpty( ) && !resync )
            {
                continue;
            }

            subscriptions.forEach( sub -> {
                final List<String> instanceIds = InstanceHome.getIdInstancesListLinkedToResourceUuid( sub.getResource( ).getUuid( ) );
                sub.getResource( ).setInstances( InstanceHome.getInstancesListByIds( instanceIds ) );
            } );

            addNewHistory( api.getUuid( ), HistoryTypeEnum.PUBLISH, email, "API " + api.getName( ) );
            api.setStatus( ApiStatusEnum.PUBLISHING.name( ) );
            ApiService.getInstance( ).update( api, email );

            try
            {
                if ( !subscriptions.isEmpty( ) )
                {
                    configGeneratorService.generateSubscriptions( subscriptions, "Création des souscriptions vers l'api " + api.getName( ), email );
                }
                // the repository only keeps the routes the APIM publishes: routes without subscriber, of deleted resources, of
                // unpublished or archived APIs are removed
                alignPublishedResources( configGeneratorService, "Alignement des routes après publication de l'api " + api.getName( ), email );
                ApiService.getInstance( ).updateStatus( apiUuid, ApiStatusEnum.PUBLISHED.name( ), email );
                subscriptions.forEach( sub -> {
                    sub.setStatus( SubscriptionStatusEnum.PUBLISHED.name( ) );
                    SubscriptionService.getInstance( ).update( sub, email );
                } );
            }
            catch( final Exception e )
            {
                AppLogService.error( "Publication of api " + apiUuid + " failed", e );
                ApiService.getInstance( ).updateStatus( apiUuid, ApiStatusEnum.PUBLISH_ERROR.name( ), email );
            }
        }
    }


    /**
     * returns the TAGS of all the entities.
     *
     * @return List of tags
     */
    public List<String> getApisByTags(List<String> tags )
    {
        return ApiHome.getuuidsByTags( tags );
    }

    /**
     * returns the TAGS of all the entities.
     *
     * @return List of tags
     */
    public List<String> getApisByPath(String path )
    {
        return ApiHome.getuuidsByPath( path );
    }

    /**
     * The path prefix of the routes of an API, as the generator writes it ({@code /<path>/<version>/}).
     *
     * @param api
     *            the api
     * @return the prefix, ending with a slash
     */
    public static String getRoutePrefix( final Api api )
    {
        return ( "/" + Objects.toString( api.getPath( ), "" ) + "/" + Objects.toString( api.getVersion( ), "" ) + "/" ).replaceAll( "/+", "/" );
    }

    /**
     * Finds an API whose routes may take the requests of the given one, or the reverse: two APIs that are not archived must not have
     * one route prefix starting with the other ({@code /luteceai/0.1/} and {@code /luteceai/0.1/v1/1.0/}, or the same path and
     * version), so that the order of the routes of an API never depends on another API.
     *
     * @param api
     *            the api, created or changed (its own uuid is ignored)
     * @return the first overlapping api
     */
    public Optional<Api> findOverlappingApi( final Api api )
    {
        final String prefix = getRoutePrefix( api );
        return ApiHome.getApisList( ).stream( )
                .filter( other -> !other.getArchived( ) && ( api.getUuid( ) == null || !api.getUuid( ).equals( other.getUuid( ) ) ) )
                .filter( other -> {
                    final String otherPrefix = getRoutePrefix( other );
                    return otherPrefix.startsWith( prefix ) || prefix.startsWith( otherPrefix );
                } ).findFirst( );
    }

    /**
     * returns the TAGS of all the entities.
     *
     * @return List of tags
     */
    public List<String> getApisByPathAndVersion(String path, String version )
    {
        return ApiHome.getuuidsByPathAndVersion( path, version );
    }


    public List<String> getDistinctStatus() {
        return ApiHome.getDistinctStatus( );
    }
}
